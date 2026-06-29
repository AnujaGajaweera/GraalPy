"""
graalpy.commands — command registration (Phase 3 stub)
======================================================

This module will provide Brigadier command registration helpers in Phase 3.

In the meantime the raw Java interop pattern works:

::

    import java
    CommandRegistrationCallback = java.type(
        "net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback"
    )
    CommandManager = java.type("net.minecraft.server.command.CommandManager")

    def register_commands(dispatcher, registry_access, environment):
        dispatcher.register(
            CommandManager.literal("hello")
                .executes(lambda ctx: (
                    ctx.getSource().sendFeedback(
                        lambda: java.type("net.minecraft.text.Text")
                            .literal("Hello from Python!"),
                        False,
                    ) or 1
                ))
        )

    CommandRegistrationCallback.EVENT.register(register_commands)

Phase 3 goal
------------
Replace the above with:

::

    import graalpy.commands as commands

    @commands.register("hello")
    def hello(ctx):
        ctx.source.send("Hello from Python!")

This stub exists so ``import graalpy.commands`` does not raise an
``ImportError`` while Phase 3 is not yet implemented.
"""

import warnings as _warnings

def register(name: str, **kwargs):
    """
    **Phase 3 stub** — raises ``NotImplementedError`` at call time.

    Use raw Java interop (see module docstring) until Phase 3 ships.
    """
    def decorator(fn):
        _warnings.warn(
            "graalpy.commands.register is a Phase 3 stub and not yet implemented. "
            "Use raw Java Brigadier interop for now. "
            "See graalpy/commands.py for examples.",
            stacklevel=2,
        )
        raise NotImplementedError(
            "graalpy.commands is not yet implemented (Phase 3). "
            "Use raw Java interop via `import java` instead."
        )
    return decorator
