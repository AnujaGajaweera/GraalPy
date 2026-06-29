"""
graalpy._bridge — internal Polyglot host bridge
===============================================

Imports the ``InteropBridge`` Java singleton that was injected into the shared
Polyglot context by ``SharedEngine`` during engine initialisation.

**Do not import this from user Python-mod code directly** — use the public
``graalpy.blocks``, ``graalpy.events`` etc. modules instead.  This module is
an implementation detail that may change without notice.

The bridge object exposes these Java methods to Python
(see ``InteropBridge.java`` for full Javadoc):

    _bridge.registerBlock(namespace, path, block_instance) -> Block
    _bridge.registerBlockItem(namespace, path, block_instance) -> BlockItem
    _bridge.registerItem(namespace, path, item_instance) -> Item
    _bridge.createBlockSettings() -> AbstractBlock.Settings
    _bridge.mapColor(name: str) -> MapColor
    _bridge.onBlockUse(callable) -> None
    _bridge.onBlockBreak(callable) -> None
    _bridge.onPlayerJoin(callable) -> None
    _bridge.identifier(namespace, path) -> Identifier
    _bridge.identifierOf(namespaced_id: str) -> Identifier
"""

import polyglot as _polyglot

# Retrieve the host object injected by SharedEngine.bootstrapSdk()
_bridge = _polyglot.import_value("__graalpy_bridge__")
