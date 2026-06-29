"""
graalpy.blocks — block registration API
========================================

Provides a decorator-based interface for registering custom Minecraft blocks
written entirely in Python.

Quick-start
-----------
::

    import graalpy.blocks as blocks

    @blocks.register("mymod:my_block", map_color="GOLD", strength=2.0)
    class MyBlock(blocks.Block):
        def on_use(self, state, world, pos, player, hit):
            \"\"\"Right-click handler — runs on both client and server.\"\"\"
            if not world.isClient():
                from java import type as jtype
                Text = jtype("net.minecraft.text.Text")
                player.sendMessage(Text.literal("Hello from Python!"), False)

Java escape hatch
-----------------
If you need full control beyond what the ``@blocks.register`` decorator offers:

::

    import java
    Block = java.type("net.minecraft.block.Block")
    AbstractBlock = java.type("net.minecraft.block.AbstractBlock")
    settings = AbstractBlock.Settings.create()

    class RawBlock(java.extend(Block)):
        def __init__(self):
            super().__init__(settings)

    import graalpy.blocks as blocks
    blocks.register_raw("mymod", "raw_block", RawBlock())

Registered blocks
-----------------
All blocks registered via this module are also registered as ``BlockItem``\\s
automatically unless ``register_item=False`` is passed to ``@blocks.register``.
"""

from graalpy._bridge import _bridge
import java as _java

# ── Public base class ─────────────────────────────────────────────────────────

# Truffle-aware Python base for block subclasses.
# Using java.extend() lets the Python class be a genuine JVM subclass of Block.
_JBlock = _java.type("net.minecraft.block.Block")
_ActionResult = _java.type("net.minecraft.util.ActionResult")

class Block(_java.extend(_JBlock)):
    """
    Base class for GraalPy custom blocks.

    Subclass this in Python, override the hooks below, then decorate the class
    with ``@graalpy.blocks.register("yourmod:your_block")``.

    All method arguments (``state``, ``world``, ``pos``, ``player``, ``hit``)
    are live Java objects — call Java methods on them directly via attribute
    access (Truffle handles dispatch).

    To reach a Java class use the ``.java`` escape hatch::

        from java import type as jtype
        Text = jtype("net.minecraft.text.Text")
    """

    def __init__(self, settings=None):
        if settings is None:
            settings = _bridge.createBlockSettings()
        super().__init__(settings)

    # ── Override-able hooks ───────────────────────────────────────────────────

    def on_use(self, state, world, pos, player, hit):
        """
        Called when a player right-clicks this block.
        Return ``ActionResult.SUCCESS`` to consume the interaction, or leave
        the default (``ActionResult.PASS``) to pass through.
        """
        return None  # default: no override

    # ── Truffle interop glue ─────────────────────────────────────────────────
    # Minecraft calls the Java method ``onUse``; we translate to our Pythonic hook.

    def onUse(self, state, world, pos, player, hit):
        result = self.on_use(state, world, pos, player, hit)
        if result is None:
            return _ActionResult.PASS
        return result


# ── Registration helpers ──────────────────────────────────────────────────────

def register(block_id: str, *, map_color: str = "STONE_GRAY",
             strength: float = 1.5, register_item: bool = True):
    """
    Decorator that registers a :class:`Block` subclass in the Minecraft block
    registry (and optionally as a ``BlockItem``).

    Parameters
    ----------
    block_id : str
        Namespaced block identifier, e.g. ``"mymod:my_block"``.
    map_color : str
        Name of a ``MapColor`` constant (see :meth:`InteropBridge.mapColor`).
        Defaults to ``"STONE_GRAY"``.
    strength : float
        Block hardness / resistance value.  Defaults to ``1.5``.
    register_item : bool
        Whether to also register a ``BlockItem`` so the block can appear in
        the inventory.  Defaults to ``True``.

    Returns
    -------
    The decorated class (unchanged), for use as a class decorator.

    Example
    -------
    ::

        @graalpy.blocks.register("mymod:hello")
        class HelloBlock(graalpy.blocks.Block):
            def on_use(self, state, world, pos, player, hit):
                ...
    """
    if ":" not in block_id:
        raise ValueError(
            f"block_id must be namespaced (e.g. 'mymod:my_block'), got: {block_id!r}"
        )
    namespace, path = block_id.split(":", 1)

    def decorator(cls):
        settings = (
            _bridge.createBlockSettingsWithKey(namespace, path)
                .mapColor(_bridge.mapColor(map_color))
                .strength(strength, strength)
        )
        instance = cls(settings)
        registered = _bridge.registerBlock(namespace, path, instance)
        if register_item:
            _bridge.registerBlockItem(namespace, path, registered)
        # Stash the registered reference on the class for introspection
        cls._registered = registered
        cls._block_id = block_id
        return cls

    return decorator


def register_raw(namespace: str, path: str, block_instance, register_item: bool = True):
    """
    Register a pre-constructed block instance without using the decorator
    pattern.  Useful when the block is created outside of GraalPy's class
    hierarchy (e.g. a plain Truffle host-extension subclass).

    Parameters
    ----------
    namespace : str
        Minecraft namespace.
    path : str
        Registry path.
    block_instance
        A fully-constructed block (Java ``Block`` or Python subclass thereof).
    register_item : bool
        Whether to also register a ``BlockItem``.

    Returns
    -------
    The registered block instance returned by the registry.
    """
    registered = _bridge.registerBlock(namespace, path, block_instance)
    if register_item:
        _bridge.registerBlockItem(namespace, path, registered)
    return registered
