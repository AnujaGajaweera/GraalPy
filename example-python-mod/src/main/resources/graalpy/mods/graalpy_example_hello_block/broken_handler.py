"""
broken_handler.py — Phase 1 traceback demonstration
====================================================
This module is NOT loaded automatically. It exists to demonstrate that
GraalPy's PythonTracebackFormatter strips raw Java frames and produces a
readable Python-only traceback.

To trigger it, add this to main.py's on_load():

    from broken_handler import trigger_error
    trigger_error()

Expected log output (clean Python traceback, no Java frames):

    [GraalPy] Unhandled exception in Python mod 'example_hello_block'
    Traceback (most recent call last):
      File "main.py", line N, in on_load
      File "broken_handler.py", line 32, in trigger_error
      File "broken_handler.py", line 40, in _inner
    ZeroDivisionError: integer division or modulo by zero

What you should NOT see:
    at com.oracle.truffle.polyglot.PolyglotContextImpl.eval(...)
    at org.graalvm.sdk.polyglot.Context.eval(...)
    ... (40+ Java frames)
"""


def trigger_error():
    """Deliberately raises an error to prove clean traceback formatting."""
    print("[BrokenHandler] About to divide by zero — expect a clean Python traceback below.")
    _inner()


def _inner():
    x = 1 // 0  # ZeroDivisionError: integer division or modulo by zero
    return x
