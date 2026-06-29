"""
graalpy.events — Fabric event subscriptions
============================================

Provides a decorator-based interface for subscribing Python callables to
Minecraft / Fabric events.

Available events
----------------
``on_block_use``
    Right-click on a block.
    Handler signature: ``(player, world, hand, pos) -> None``

``on_block_break``
    Left-click / begin mining a block.
    Handler signature: ``(player, world, hand, pos, direction) -> None``

``on_player_join``
    A player connects to the server.
    Handler signature: ``(player, server) -> None``

Usage
-----
::

    import graalpy.events as events

    @events.on_block_use
    def handle_block_use(player, world, hand, pos):
        if not world.isClient():
            print(f"[MyMod] {player.getName().getString()} used block at {pos}")

    @events.on_player_join
    def welcome(player, server):
        from java import type as jtype
        Text = jtype("net.minecraft.text.Text")
        player.sendMessage(Text.literal("Welcome from Python!"), False)

Multiple handlers per event are supported — each decorator call registers an
additional listener.  Handlers are called in registration order.

Exception handling
------------------
Any exception raised inside a handler is caught by the Java-side
``InteropBridge`` and logged as an error with the full stack trace, but will
*not* crash the game.  The event's ``ActionResult`` always returns ``PASS`` so
other listeners continue to run.

Fabric event contract
---------------------
GraalPy registers Fabric event listeners once (at handler-registration time,
not per-event-fire).  Each ``@events.on_block_use`` decorator call issues one
``UseBlockCallback.EVENT.register(...)`` call inside the bridge.  This is
correct Fabric idiom — do not register inside ``on_load`` or lifecycle hooks.
"""

from graalpy._bridge import _bridge

# ── Decorator-style subscription helpers ──────────────────────────────────────

def on_block_use(fn):
    """
    Decorator: subscribe ``fn(player, world, hand, pos)`` to the
    ``UseBlockCallback`` event (right-click on any block).

    Can also be used as a plain function call:
    ``events.on_block_use(my_handler)``

    Parameters
    ----------
    fn : callable
        Python function to call on each right-click event.

    Returns
    -------
    The function ``fn`` unchanged (allows stacking decorators).
    """
    _bridge.onBlockUse(fn)
    return fn


def on_block_break(fn):
    """
    Decorator: subscribe ``fn(player, world, hand, pos, direction)`` to the
    ``AttackBlockCallback`` event (left-click / mining start).

    Parameters
    ----------
    fn : callable
        Python function to call on each mining-start event.

    Returns
    -------
    The function ``fn`` unchanged.
    """
    _bridge.onBlockBreak(fn)
    return fn


def on_player_join(fn):
    """
    Decorator: subscribe ``fn(player, server)`` to the
    ``ServerPlayConnectionEvents.JOIN`` event.

    Parameters
    ----------
    fn : callable
        Python function to call when any player joins.

    Returns
    -------
    The function ``fn`` unchanged.
    """
    _bridge.onPlayerJoin(fn)
    return fn
