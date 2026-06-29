package dev.graalpy.core.bridge;

import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.block.Block;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.MapColor;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import org.graalvm.polyglot.Value;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Host-side bridge that the {@code graalpy} Python SDK calls into.
 *
 * <p>An instance of this class is injected into the shared Polyglot context as
 * the host object {@code __graalpy_bridge__} so Python code can do:
 * <pre>
 *   import polyglot
 *   _bridge = polyglot.import_value("__graalpy_bridge__")
 *   _bridge.register_block("mymod", "my_block", block_instance)
 * </pre>
 *
 * <p>All methods are deliberately coarse-grained — one method per high-level
 * operation — so the Python layer stays thin and testable.
 *
 * <h3>Phase 2 surface</h3>
 * <ul>
 *   <li>{@link #registerBlock(String, String, Object)} — register a Block (or
 *       Python subclass of Block) in Minecraft's block registry.</li>
 *   <li>{@link #registerBlockItem(String, String, Object)} — register a
 *       BlockItem for a previously registered block.</li>
 *   <li>{@link #registerItem(String, String, Object)} — register a bare Item.</li>
 *   <li>{@link #onBlockUse(Value)} — subscribe a Python callable to the
 *       Fabric {@code UseBlockCallback} event.</li>
 *   <li>{@link #onBlockBreak(Value)} — subscribe a Python callable to the
 *       Fabric {@code AttackBlockCallback} event (left-click / mining start).</li>
 *   <li>{@link #onPlayerJoin(Value)} — subscribe a Python callable to the
 *       Fabric {@code ServerPlayConnectionEvents.JOIN} event.</li>
 * </ul>
 */
public final class InteropBridge {

    private static final Logger LOGGER = LoggerFactory.getLogger("graalpy/bridge");

    /** Singleton — created once by PythonModLoader, reused for the session. */
    public static final InteropBridge INSTANCE = new InteropBridge();

    private InteropBridge() {}

    // ─────────────────────────────────────────────────────────────────────────
    // Block / Item Registration
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Registers a {@link Block} (or a Truffle Python subclass of Block) in the
     * Minecraft block registry.
     *
     * <p>Uses the 1.21.2+ {@code RegistryKey<Block>} pattern required to avoid
     * {@code NullPointerException: Block id not set}.
     *
     * @param namespace  Minecraft namespace string (e.g. {@code "mymod"})
     * @param path       Registry path string (e.g. {@code "magic_block"})
     * @param blockObj   The block instance — either a Java {@link Block} or a
     *                   Python host object wrapping one (Truffle interop handles
     *                   the cast transparently).
     * @return The registered block instance.
     */
    public Block registerBlock(String namespace, String path, Object blockObj) {
        Identifier id = Identifier.of(namespace, path);
        RegistryKey<Block> key = RegistryKey.of(RegistryKeys.BLOCK, id);
        Block block = (Block) blockObj; // Truffle unwraps Python-subclass to Java type
        Block registered = Registry.register(Registries.BLOCK, key, block);
        LOGGER.info("[GraalPy/bridge] Registered block: {}", id);
        return registered;
    }

    /**
     * Registers a {@link BlockItem} for a block that has already been registered.
     *
     * <p>Uses the 1.21.2+ {@code RegistryKey<Item>} pattern.
     *
     * @param namespace Minecraft namespace string
     * @param path      Registry path string (must match the block's path)
     * @param blockObj  The already-registered block instance
     * @return The registered BlockItem.
     */
    public BlockItem registerBlockItem(String namespace, String path, Object blockObj) {
        Identifier id = Identifier.of(namespace, path);
        RegistryKey<Item> itemKey = RegistryKey.of(RegistryKeys.ITEM, id);
        Block block = (Block) blockObj;
        BlockItem item = new BlockItem(block, new Item.Settings().registryKey(itemKey));
        BlockItem registered = Registry.register(Registries.ITEM, itemKey, item);
        LOGGER.info("[GraalPy/bridge] Registered block item: {}", id);
        return registered;
    }

    /**
     * Registers a bare {@link Item} in the Minecraft item registry.
     *
     * @param namespace Minecraft namespace string
     * @param path      Registry path string
     * @param itemObj   The item instance
     * @return The registered item.
     */
    public Item registerItem(String namespace, String path, Object itemObj) {
        Identifier id = Identifier.of(namespace, path);
        RegistryKey<Item> key = RegistryKey.of(RegistryKeys.ITEM, id);
        Item item = (Item) itemObj;
        Item registered = Registry.register(Registries.ITEM, key, item);
        LOGGER.info("[GraalPy/bridge] Registered item: {}", id);
        return registered;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Block.Settings factory helpers
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Creates a default {@link AbstractBlock.Settings} instance.
     * Exposed to Python so mod authors don't need to raw-import AbstractBlock.
     */
    public AbstractBlock.Settings createBlockSettings() {
        return AbstractBlock.Settings.create();
    }

    /**
     * Creates an {@link AbstractBlock.Settings} instance pre-wired with the
     * {@code RegistryKey<Block>} required in MC 1.21.2+.
     *
     * <p>Use this overload (rather than {@link #createBlockSettings()}) when
     * you know the block's namespace and path at settings-creation time.
     *
     * @param namespace  Block's namespace (e.g. {@code "mymod"})
     * @param path       Block's registry path (e.g. {@code "my_block"})
     * @return Settings object with {@code .registryKey(key)} already called.
     */
    public AbstractBlock.Settings createBlockSettingsWithKey(String namespace, String path) {
        Identifier id = Identifier.of(namespace, path);
        RegistryKey<Block> key = RegistryKey.of(RegistryKeys.BLOCK, id);
        return AbstractBlock.Settings.create().registryKey(key);
    }

    /**
     * Returns the {@link MapColor} constant for the given name string
     * (e.g. {@code "GOLD"}, {@code "STONE"}, {@code "WOOD"}).
     * Falls back to {@link MapColor#CLEAR} for unknown names.
     */
    public MapColor mapColor(String name) {
        return switch (name.toUpperCase()) {
            case "CLEAR"       -> MapColor.CLEAR;
            case "PALE_GREEN"  -> MapColor.PALE_GREEN;
            case "PALE_YELLOW" -> MapColor.PALE_YELLOW;
            case "WHITE_GRAY"  -> MapColor.WHITE_GRAY;
            case "BRIGHT_RED"  -> MapColor.BRIGHT_RED;
            case "PALE_PURPLE" -> MapColor.PALE_PURPLE;
            case "IRON_GRAY"   -> MapColor.IRON_GRAY;
            case "DARK_GREEN"  -> MapColor.DARK_GREEN;
            case "WHITE"       -> MapColor.WHITE;
            case "LIGHT_BLUE_GRAY" -> MapColor.LIGHT_BLUE_GRAY;
            case "DIRT_BROWN"  -> MapColor.DIRT_BROWN;
            case "STONE_GRAY"  -> MapColor.STONE_GRAY;
            case "WATER_BLUE"  -> MapColor.WATER_BLUE;
            case "OAK_TAN"     -> MapColor.OAK_TAN;
            case "GRASS_GREEN" -> MapColor.GRASS_GREEN;
            case "TEAL"        -> MapColor.TEAL;
            case "CLAY"        -> MapColor.CLAY;
            case "DIRT"        -> MapColor.DIRT;
            case "BLUE"        -> MapColor.BLUE;
            case "GREEN"       -> MapColor.GREEN;
            case "RED"         -> MapColor.RED;
            case "BLACK"       -> MapColor.BLACK;
            case "GOLD"        -> MapColor.GOLD;
            case "DIAMOND"     -> MapColor.DIAMOND;
            case "LAPIS_BLUE"  -> MapColor.LAPIS_BLUE;
            case "EMERALD"     -> MapColor.EMERALD;
            case "SPRUCE_BROWN" -> MapColor.SPRUCE_BROWN;
            case "DARK_RED"    -> MapColor.DARK_RED;
            case "TERRACOTTA_WHITE" -> MapColor.TERRACOTTA_WHITE;
            case "ORANGE"      -> MapColor.ORANGE;
            case "MAGENTA"     -> MapColor.MAGENTA;
            case "LIGHT_BLUE"  -> MapColor.LIGHT_BLUE;
            case "YELLOW"      -> MapColor.YELLOW;
            case "LIME"        -> MapColor.LIME;
            case "PINK"        -> MapColor.PINK;
            case "GRAY"        -> MapColor.GRAY;
            case "LIGHT_GRAY"  -> MapColor.LIGHT_GRAY;
            case "CYAN"        -> MapColor.CYAN;
            case "PURPLE"      -> MapColor.PURPLE;
            case "BROWN"       -> MapColor.BROWN;
            default -> {
                LOGGER.warn("[GraalPy/bridge] Unknown MapColor '{}', using CLEAR", name);
                yield MapColor.CLEAR;
            }
        };
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Event subscriptions
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Subscribes a Python callable to the Fabric {@code UseBlockCallback} event
     * (right-click on block).
     *
     * <p>The callable will be invoked with {@code (player, world, hand, pos)}
     * on each right-click interaction. Return value is ignored (Fabric's
     * ActionResult is computed by GraalPy's handler and always passes through).
     *
     * @param pyCallable A Polyglot {@link Value} that {@code canExecute()}.
     */
    public void onBlockUse(Value pyCallable) {
        if (pyCallable == null || !pyCallable.canExecute()) {
            LOGGER.warn("[GraalPy/bridge] onBlockUse: provided callable is null or not executable");
            return;
        }
        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            try {
                pyCallable.execute(player, world, hand, hitResult.getBlockPos());
            } catch (Exception e) {
                LOGGER.error("[GraalPy/bridge] Exception in onBlockUse handler", e);
            }
            return ActionResult.PASS;
        });
        LOGGER.debug("[GraalPy/bridge] Registered onBlockUse handler");
    }

    /**
     * Subscribes a Python callable to the Fabric {@code AttackBlockCallback} event
     * (left-click / start-mining).
     *
     * <p>The callable will be invoked with {@code (player, world, hand, pos, direction)}.
     *
     * @param pyCallable A Polyglot {@link Value} that {@code canExecute()}.
     */
    public void onBlockBreak(Value pyCallable) {
        if (pyCallable == null || !pyCallable.canExecute()) {
            LOGGER.warn("[GraalPy/bridge] onBlockBreak: provided callable is null or not executable");
            return;
        }
        AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> {
            try {
                pyCallable.execute(player, world, hand, pos, direction);
            } catch (Exception e) {
                LOGGER.error("[GraalPy/bridge] Exception in onBlockBreak handler", e);
            }
            return ActionResult.PASS;
        });
        LOGGER.debug("[GraalPy/bridge] Registered onBlockBreak handler");
    }

    /**
     * Subscribes a Python callable to the Fabric
     * {@code ServerPlayConnectionEvents.JOIN} event (player joins the server).
     *
     * <p>The callable will be invoked with {@code (handler, server)}.
     *
     * @param pyCallable A Polyglot {@link Value} that {@code canExecute()}.
     */
    public void onPlayerJoin(Value pyCallable) {
        if (pyCallable == null || !pyCallable.canExecute()) {
            LOGGER.warn("[GraalPy/bridge] onPlayerJoin: provided callable is null or not executable");
            return;
        }
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            try {
                pyCallable.execute(handler.player, server);
            } catch (Exception e) {
                LOGGER.error("[GraalPy/bridge] Exception in onPlayerJoin handler", e);
            }
        });
        LOGGER.debug("[GraalPy/bridge] Registered onPlayerJoin handler");
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Identifier factory
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Creates a Minecraft {@link Identifier} from namespace + path strings.
     * Exposed so Python authors don't need to raw-import the class.
     */
    public Identifier identifier(String namespace, String path) {
        return Identifier.of(namespace, path);
    }

    /**
     * Creates an {@link Identifier} from a colon-separated string such as
     * {@code "mymod:my_block"}.
     */
    public Identifier identifierOf(String namespacedId) {
        return Identifier.tryParse(namespacedId);
    }
}
