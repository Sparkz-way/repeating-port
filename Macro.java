package port.repeating;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.text.Text;
import port.repeating.mixin.KeyBindingAccessor;

/** Records key state each tick and plays it back through the same keys. */
public final class Macro {
    private enum Mode { IDLE, RECORDING, PLAYING }

    /** How close you must be to the starting point to begin a replay or a new loop. */
    private static final double START_TOLERANCE = 0.7;
    /** How far you may stray from the recorded path before the replay stops. */
    private static final double DRIFT_LIMIT = 2.0;
    private static final int MAX_TICKS = 20 * 60 * 30;

    private final List<Frame> frames = new ArrayList<>();
    private Mode mode = Mode.IDLE;
    private boolean loop;
    private boolean awaitingSlot;
    private int index;
    private float lastHealth;
    private ClientPlayerEntity owner;

    private final Settings settings;
    private final Storage storage;
    /** What is being played: the main recording, or the second one after the trigger. */
    private List<Frame> active = List.of();
    private List<Frame> second = List.of();
    private boolean triggered;
    private int overlapTicks;
    /** Shifts the second recording so it starts wherever you are standing. */
    private double offsetX, offsetY, offsetZ;

    public Macro(Settings settings, Storage storage) {
        this.settings = settings;
        this.storage = storage;
    }

    public List<Frame> frames() {
        return List.copyOf(frames);
    }

    public void replaceFrames(MinecraftClient client, List<Frame> loaded) {
        stop(client, "Stopped");
        frames.clear();
        frames.addAll(loaded);
        say(client, "Loaded " + seconds(frames.size()));
    }

    public int frameCount() {
        return frames.size();
    }

    public boolean looping() {
        return loop;
    }

    public void toggleLoop(MinecraftClient client) {
        loop = !loop;
        say(client, "Looping " + (loop ? "on" : "off"));
    }

    public void toggleRecord(MinecraftClient client) {
        if (mode == Mode.RECORDING) {
            stop(client, "Recorded " + seconds(frames.size()));
            return;
        }
        stop(client, "Stopped");
        if (!ready(client)) return;
        frames.clear();
        owner = client.player;
        mode = Mode.RECORDING;
        say(client, "Recording");
    }

    public void togglePlay(MinecraftClient client) {
        if (mode == Mode.PLAYING) {
            stop(client, "Replay stopped");
            return;
        }
        stop(client, "Recorded " + seconds(frames.size()));
        if (!ready(client)) return;
        if (frames.isEmpty()) {
            say(client, "Nothing recorded");
            return;
        }
        double distance = distanceTo(client.player, frames.get(0));
        if (distance > START_TOLERANCE) {
            Frame f = frames.get(0);
            say(client, String.format("Go to the start first: %.1f %.1f %.1f (%.1f blocks away)", f.x(), f.y(), f.z(), distance));
            return;
        }
        second = List.of();
        if (settings.enabled) {
            try {
                second = storage.load(settings.recording);
            } catch (IOException | IllegalArgumentException e) {
                say(client, "Pick a second recording in the menu (U), or turn the trigger off");
                return;
            }
            if (second.isEmpty()) {
                say(client, "The second recording is empty");
                return;
            }
        }
        active = frames;
        triggered = false;
        overlapTicks = 0;
        offsetX = offsetY = offsetZ = 0;
        owner = client.player;
        lastHealth = owner.getHealth();
        index = 0;
        mode = Mode.PLAYING;
        say(client, loop ? "Replaying (loop)" : "Replaying");
    }

    public void stop(MinecraftClient client, String reason) {
        if (mode == Mode.IDLE) return;
        if (mode == Mode.PLAYING) {
            for (KeyBinding key : keys(client.options)) {
                key.setPressed(false);
                ((KeyBindingAccessor) key).repeating$setTimesPressed(0);
            }
        }
        mode = Mode.IDLE;
        awaitingSlot = false;
        say(client, reason);
    }

    public void startTick(MinecraftClient client) {
        if (mode == Mode.IDLE) return;
        ClientPlayerEntity player = client.player;
        if (player == null || player != owner || !player.isAlive()) {
            stop(client, "Stopped: you died or changed world");
            return;
        }
        if (client.currentScreen != null) {
            // Nothing typed or clicked inside menus is recorded or replayed.
            if (mode == Mode.PLAYING) stop(client, "Replay stopped: a screen was opened");
            return;
        }
        if (mode == Mode.RECORDING) record(client, player);
        else play(client, player);
    }

    /** Hotbar keys are handled during the tick, so the slot is read afterwards. */
    public void endTick(MinecraftClient client) {
        if (!awaitingSlot || client.player == null) return;
        int last = frames.size() - 1;
        frames.set(last, frames.get(last).withSlot(client.player.getInventory().getSelectedSlot()));
        awaitingSlot = false;
    }

    private void record(MinecraftClient client, ClientPlayerEntity player) {
        KeyBinding[] keys = keys(client.options);
        int held = 0;
        int[] clicks = new int[keys.length];
        for (int i = 0; i < keys.length; i++) {
            if (keys[i].isPressed()) held |= 1 << i;
            clicks[i] = ((KeyBindingAccessor) keys[i]).repeating$getTimesPressed();
        }
        frames.add(new Frame(held, clicks, player.getYaw(), player.getPitch(),
                player.getInventory().getSelectedSlot(), player.getX(), player.getY(), player.getZ()));
        awaitingSlot = true;
        if (frames.size() >= MAX_TICKS) {
            endTick(client);
            stop(client, "Recording stopped at 30 minutes");
        }
    }

    private void play(MinecraftClient client, ClientPlayerEntity player) {
        if (player.getHealth() < lastHealth) {
            stop(client, "Replay stopped: you took damage");
            return;
        }
        lastHealth = player.getHealth();

        if (settings.enabled && !triggered && !second.isEmpty()) {
            overlapTicks = overlapped(client, player) ? overlapTicks + 1 : 0;
            if (overlapTicks >= Math.round(settings.seconds * 20)) switchToSecond(client, player);
        }

        if (index >= active.size()) {
            if (triggered) {
                stop(client, "Second recording finished");
                return;
            }
            if (!loop) {
                stop(client, "Replay finished");
                return;
            }
            if (distanceTo(player, active.get(0)) > START_TOLERANCE) {
                stop(client, "Loop stopped: it did not end where it started");
                return;
            }
            index = 0;
        }

        Frame frame = active.get(index);
        if (distance(player, frame.x() + offsetX, frame.y() + offsetY, frame.z() + offsetZ) > DRIFT_LIMIT) {
            stop(client, "Replay stopped: you are off the recorded path");
            return;
        }

        player.setYaw(frame.yaw());
        player.setPitch(frame.pitch());
        player.getInventory().setSelectedSlot(frame.slot());

        KeyBinding[] keys = keys(client.options);
        for (int i = 0; i < keys.length; i++) {
            keys[i].setPressed((frame.held() & (1 << i)) != 0);
            ((KeyBindingAccessor) keys[i]).repeating$setTimesPressed(frame.clicks()[i]);
        }

        if (index % 20 == 0) say(client, "Replaying " + seconds(index) + " / " + seconds(active.size()));
        index++;
    }

    private static boolean overlapped(MinecraftClient client, ClientPlayerEntity player) {
        return client.world != null && client.world.getPlayers().stream().anyMatch(other ->
                other != player && !other.isSpectator() && other.getBoundingBox().intersects(player.getBoundingBox()));
    }

    private void switchToSecond(MinecraftClient client, ClientPlayerEntity player) {
        for (KeyBinding key : keys(client.options)) {
            key.setPressed(false);
            ((KeyBindingAccessor) key).repeating$setTimesPressed(0);
        }
        Frame first = second.get(0);
        offsetX = player.getX() - first.x();
        offsetY = player.getY() - first.y();
        offsetZ = player.getZ() - first.z();
        active = second;
        index = 0;
        triggered = true;
        say(client, "Player overlap: playing " + settings.recording);
    }

    private boolean ready(MinecraftClient client) {
        if (client.player == null) return false;
        GameOptions o = client.options;
        if (o.getSneakToggled().getValue() || o.getSprintToggled().getValue()
                || o.getAttackToggled().getValue() || o.getUseToggled().getValue()) {
            say(client, "Set sneak, sprint, attack and use to Hold in Controls first");
            return false;
        }
        return true;
    }

    /** Order matters: saved recordings refer to these positions. */
    private static KeyBinding[] keys(GameOptions o) {
        return new KeyBinding[] {
            o.forwardKey, o.backKey, o.leftKey, o.rightKey, o.jumpKey, o.sneakKey, o.sprintKey,
            o.attackKey, o.useKey, o.dropKey, o.swapHandsKey
        };
    }

    private static double distanceTo(ClientPlayerEntity player, Frame frame) {
        return distance(player, frame.x(), frame.y(), frame.z());
    }

    private static double distance(ClientPlayerEntity player, double x, double y, double z) {
        double dx = player.getX() - x;
        double dy = player.getY() - y;
        double dz = player.getZ() - z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static String seconds(int ticks) {
        return (ticks / 20) + "s";
    }

    public static void say(MinecraftClient client, String message) {
        if (client.player != null) client.player.sendMessage(Text.literal(message), true);
    }
}
