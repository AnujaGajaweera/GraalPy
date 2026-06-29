"""
graalpy — Pythonic SDK for Minecraft Fabric mods
=================================================

This package is shipped inside graalpy-core.jar and is automatically available
to every Python mod that uses GraalPy.  Python mods should ``import graalpy``
(or submodules) rather than reaching into raw Java interop wherever this package
provides the needed functionality.

Submodules
----------
graalpy.blocks      — block registration and settings helpers
graalpy.items       — item registration helpers
graalpy.events      — Fabric event subscriptions (block use/break, player join)
graalpy.commands    — command registration (Phase 3 stub)
graalpy.java        — thin re-export of the ``java`` polyglot module for
                      the `.java` escape hatch pattern

Security notice
---------------
GraalPy v1 has NO sandboxing.  Python mods execute with full JVM host trust,
identical to a Java mod.  This package does not add any restrictions.

Raw Java interop
----------------
With ``allowAllAccess(True)`` you can reach any Java class at any time:

    import java
    SharedConstants = java.type("net.minecraft.SharedConstants")
    print(SharedConstants.getGameVersion().getName())

The ``graalpy.java`` shorthand is a convenience re-export of that module.
"""

from graalpy import blocks, items, events, commands
from graalpy._bridge import _bridge  # the host InteropBridge singleton

__version__ = "0.2.0"
__all__ = ["blocks", "items", "events", "commands", "_bridge"]
