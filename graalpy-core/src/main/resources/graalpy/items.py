"""
graalpy.items — item registration API
======================================

Provides helpers for registering custom Minecraft items written in Python.

Quick-start
-----------
::

    import graalpy.items as items

    @items.register("mymod:my_item", max_stack=64)
    class MyItem(items.Item):
        def use(self, world, user, hand):
            \"\"\"Called when a player right-clicks with this item in hand.\"\"\"
            from java import type as jtype
            Text = jtype("net.minecraft.text.Text")
            user.sendMessage(Text.literal("Hello from a Python item!"), False)
            return super().use(world, user, hand)

Java escape hatch
-----------------
::

    import java
    Item = java.type("net.minecraft.item.Item")
    settings = Item.Settings()

    class RawItem(java.extend(Item)):
        def __init__(self):
            super().__init__(settings)

    import graalpy.items as items
    items.register_raw("mymod", "raw_item", RawItem())
"""

from graalpy._bridge import _bridge
import java as _java

# ── Public base class ─────────────────────────────────────────────────────────

_JItem = _java.type("net.minecraft.item.Item")
_TypedActionResult = _java.type("net.minecraft.util.TypedActionResult")
_ActionResult = _java.type("net.minecraft.util.ActionResult")

class Item(_java.extend(_JItem)):
    """
    Base class for GraalPy custom items.

    Subclass this, override hook methods, and decorate with
    ``@graalpy.items.register("yourmod:your_item")``.

    All arguments are live Java objects — call methods on them directly.
    """

    def __init__(self, settings=None):
        if settings is None:
            settings = _JItem.Settings()
        super().__init__(settings)

    def on_use(self, world, user, hand):
        """
        Called when a player right-clicks with this item.
        Return a ``TypedActionResult`` or ``None`` to use the default.
        """
        return None

    def use(self, world, user, hand):
        result = self.on_use(world, user, hand)
        if result is None:
            return super().use(world, user, hand)
        return result


# ── Registration helpers ──────────────────────────────────────────────────────

def register(item_id: str, *, max_stack: int = 64):
    """
    Decorator that registers an :class:`Item` subclass in the Minecraft item
    registry.

    Parameters
    ----------
    item_id : str
        Namespaced item identifier, e.g. ``"mymod:my_item"``.
    max_stack : int
        Maximum stack size (1-64).  Defaults to ``64``.

    Returns
    -------
    The decorated class (unchanged), for use as a class decorator.
    """
    if ":" not in item_id:
        raise ValueError(
            f"item_id must be namespaced (e.g. 'mymod:my_item'), got: {item_id!r}"
        )
    namespace, path = item_id.split(":", 1)

    def decorator(cls):
        settings = _JItem.Settings().maxCount(max_stack)
        instance = cls(settings)
        registered = _bridge.registerItem(namespace, path, instance)
        cls._registered = registered
        cls._item_id = item_id
        return cls

    return decorator


def register_raw(namespace: str, path: str, item_instance):
    """
    Register a pre-constructed item instance without the decorator pattern.

    Parameters
    ----------
    namespace : str
        Minecraft namespace.
    path : str
        Registry path.
    item_instance
        A fully-constructed item instance.

    Returns
    -------
    The registered item instance.
    """
    return _bridge.registerItem(namespace, path, item_instance)
