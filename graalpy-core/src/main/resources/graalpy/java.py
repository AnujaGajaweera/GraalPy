"""
graalpy.java — re-export of the Truffle ``java`` polyglot module
=================================================================

Convenience re-export so users can write:

::

    from graalpy.java import type as jtype
    Block = jtype("net.minecraft.block.Block")

instead of remembering to ``import java`` directly.  Both forms work —
this module is purely a discoverability aid.

The ``import java`` form is slightly more efficient (avoids one import
level) and should be preferred in performance-sensitive inner loops.

Available attributes
--------------------
``java.type(class_name: str)``
    Returns the Java class for the given fully-qualified class name.
    Equivalent to ``Class.forName(class_name)`` at the Truffle level.

``java.extend(*java_classes)``
    Returns a Python metaclass that lets you subclass one or more Java
    classes/interfaces.

``java.is_type(obj)``
    Returns ``True`` if ``obj`` is a Java type (class object).

``java.is_object(obj)``
    Returns ``True`` if ``obj`` is a live Java object (not a type).

``java.isinstance(obj, java_type)``
    Java-aware isinstance check.

Examples
--------
::

    from graalpy import java
    Block = java.type("net.minecraft.block.Block")
    Text  = java.type("net.minecraft.text.Text")

    class MyBlock(java.extend(Block)):
        def onUse(self, state, world, pos, player, hit):
            player.sendMessage(Text.literal("Right-clicked!"), False)
            from java import type as jt
            return jt("net.minecraft.util.ActionResult").SUCCESS
"""

import java as _java_module

# Re-export everything from the Truffle java module
type     = _java_module.type
extend   = _java_module.extend
is_type  = _java_module.is_type
is_object= _java_module.is_object
isinstance = _java_module.isinstance

__all__ = ["type", "extend", "is_type", "is_object", "isinstance"]
