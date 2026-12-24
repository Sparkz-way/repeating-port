package port.repeating;

import java.nio.file.Path;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public final class RepeatingClient implements ClientModInitializer {
    private final Path dir = FabricLoader.getInstance().getConfigDir().resolve("repeating-port");
    private final Storage storage = new Storage(dir);
    private final Settings settings = new Settings(dir.resolve("settings.properties"));
    private final Macro macro = new Macro(settings, storage, new Storage(dir.resolve("trigger")));

    @Override
    public void onInitializeClient() {
        KeyBinding.Category category = KeyBinding.Category.create(Identifier.of("repeating-port", "main"));
        KeyBinding record = key("record", GLFW.GLFW_KEY_J, category);
        KeyBinding play = key("play", GLFW.GLFW_KEY_K, category);
        KeyBinding loop = key("loop", GLFW.GLFW_KEY_H, category);
        KeyBinding menu = key("settings", GLFW.GLFW_KEY_U, category);

        ClientTickEvents.START_CLIENT_TICK.register(macro::startTick);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            macro.endTick(client);
            while (record.wasPressed()) macro.toggleRecord(client);
            while (play.wasPressed()) macro.togglePlay(client);
            while (loop.wasPressed()) macro.toggleLoop(client);
            while (menu.wasPressed()) client.setScreen(new MenuScreen(macro, settings, storage));
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
                client.execute(() -> macro.stop(client, "Stopped")));

    }

    private static KeyBinding key(String name, int code, KeyBinding.Category category) {
        return KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.repeating-port." + name, InputUtil.Type.KEYSYM, code, category));
    }
}
