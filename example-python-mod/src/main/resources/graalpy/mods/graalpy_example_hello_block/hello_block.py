"""
hello_block.py — Phase 1 raw-interop block (kept for reference)
================================================================
This module is NO LONGER loaded by main.py in Phase 2.  It is preserved
as a reference showing the raw Truffle interop pattern that the Phase 2
``graalpy.blocks`` SDK replaced.

In Phase 1, this file was imported by main.py and the block class was
manually registered via raw Java registry calls.  Phase 2 replaced that
with:

    @graalpy.blocks.register("graalpy_example_hello_block:hello_block",
                              map_color="GOLD", strength=2.0)
    class HelloBlock(graalpy.blocks.Block):
        def on_use(self, state, world, pos, player, hit): ...

The raw pattern below still works and is still a valid escape hatch when
``graalpy.blocks`` does not expose what you need.

Phase 1 raw pattern (for reference)
-------------------------------------

    import java
    _Block        = java.type("net.minecraft.block.Block")
    _ActionResult = java.type("net.minecraft.util.ActionResult")
    BLOCK_ID = "hello_block"

    class HelloBlock(java.extend(_Block)):
        def __init__(self, settings):
            super().__init__(settings)

        def onUse(self, state, world, pos, player, hit):
            if not world.isClient():
                _Text = java.type("net.minecraft.text.Text")
                player.sendMessage(
                    _Text.literal("[GraalPy] Hello from Python! Block at: " + str(pos)),
                    False,
                )
            return _ActionResult.SUCCESS

To re-enable this module: import it from main.py and call
``blocks.register_raw("graalpy_example_hello_block", BLOCK_ID, HelloBlock(settings))``.
"""
