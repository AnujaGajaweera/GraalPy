"""
main.py — entry-point for the 'graalpy_example_hello_block' Python mod.
========================================================================
GraalPy evaluates this file once after dependency-sorting all Python mods,
then wires the four lifecycle functions defined below to Fabric events.
No explicit event registration is needed — just define the functions.

Phase 2 SDK usage
-----------------
This example now uses the ``graalpy`` SDK for block registration and event
subscriptions, replacing the raw Java interop from Phase 1.
Raw interop is still shown in comments as the ``.java`` escape hatch.
"""

# ── GraalPy SDK imports ───────────────────────────────────────────────────────
import graalpy.blocks as blocks
import graalpy.events as events

# ── .java escape hatch (still works for anything not in the SDK) ──────────────
import java
_SharedConstants = java.type("net.minecraft.SharedConstants")

print(f"[HelloBlock] Module loaded on Minecraft {_SharedConstants.getGameVersion().getName()}")


# ── Custom block class ────────────────────────────────────────────────────────

@blocks.register("graalpy_example_hello_block:hello_block",
                 map_color="GOLD", strength=2.0)
class HelloBlock(blocks.Block):
    """
    A custom block registered entirely from Python.

    Demonstrates:
    1. ``@blocks.register`` decorator — no manual registry calls.
    2. ``on_use`` override — clean Pythonic hook name, no raw Java signature.
    3. ``.java`` escape hatch inside the method for types not yet in the SDK.
    """

    def on_use(self, state, world, pos, player, hit):
        """Right-click: send the player a Python-generated chat message."""
        if not world.isClient():
            # .java escape hatch — Text is not yet in the SDK
            Text = java.type("net.minecraft.text.Text")
            player.sendMessage(
                Text.literal(f"[GraalPy] Hello from Python! Block at: {pos}"),
                False,  # actionBar=False → chat overlay
            )
        return java.type("net.minecraft.util.ActionResult").SUCCESS


# ── Event subscriptions ───────────────────────────────────────────────────────
# Registered at module-eval time (before on_load), which is correct Fabric idiom.

@events.on_block_use
def _log_block_use(player, world, hand, pos):
    """Log every right-click on any block (server-side only)."""
    if not world.isClient():
        name = player.getName().getString()
        print(f"[HelloBlock] {name} right-clicked block at {pos}")


@events.on_player_join
def _welcome_player(player, server):
    """Send a welcome message when any player joins."""
    Text = java.type("net.minecraft.text.Text")
    player.sendMessage(
        Text.literal("[GraalPy] Welcome! This server runs Python mods."),
        False,
    )


# ── Lifecycle hooks ───────────────────────────────────────────────────────────

def on_load():
    """
    Runs once immediately after this script is evaluated.
    Block registration happens at decoration time (above), so on_load is
    typically used for second-pass setup or logging.
    """
    print(f"[HelloBlock] on_load() — HelloBlock registered as "
          f"graalpy_example_hello_block:hello_block (id={HelloBlock._block_id})")

    # ── Phase 2 traceback demo ────────────────────────────────────────────────
    # Uncomment the two lines below to see the clean Python traceback formatter:
    #   from broken_handler import trigger_error
    #   trigger_error()


def on_world_load(world):
    """Runs when any server world/dimension loads."""
    dim = world.getRegistryKey().getValue()
    print(f"[HelloBlock] on_world_load() — dimension: {dim}")


def on_tick(server):
    """Runs every server tick. Keep this cheap; heavy work should be rate-limited."""
    pass  # nothing to do every tick for this example


def on_unload():
    """Runs on server shutdown, in reverse mod-load order."""
    print("[HelloBlock] on_unload() — goodbye!")
