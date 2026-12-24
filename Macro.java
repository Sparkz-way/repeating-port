package port.repeating;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.text.Text;
import port.repeating.mixin.KeyBindingAccessor;

/** Records key state each tick and plays it back through the same keys. */
public final class Macro {
    private enum Mode { IDLE, RECORDING, PLAYING }

    private static final String TRIGGER = "trigger";
    /** How close you must be to the starting point to begin a replay or a new loop. */
    private static final double START_TOLERANCE = 0.7;
    private static final int MAX_TICKS = 20 * 60 * 30;

    private final Settings settings;
    private final Storage storage;
    private final Storage triggerStorage;

    /** The selected recording. */
    private final List<Frame> frames = new ArrayList<>();
    /** What is being recorded right now. */
    private final List<Frame> take = new ArrayList<>();
    /** What is being played: the selected recording or the trigger recording. */
    private List<Frame> active = List.of();
    private Mode mode = Mode.IDLE;
    private boolean recordingTrigger;
    private boolean triggered;
    private boolean awaitingSlot;
    private int index;
    private int touchTicks;
    private int clock;
    private int quietTicks;
    private float lastHealth;
    private ClientPlayerEntity owner;
    /** Shifts the trigger recording so it starts wherever you are standing. */
    private double offsetX, offsetY, offsetZ;

    public Macro(Settings settings, Storage storage, Storage triggerStorage) {
        this.settings = settings;
        this.storage = storage;
        this.triggerStorage = triggerStorage;
        if (!settings.selected.isEmpty()) {
            try {
                frames.addAll(storage.load(settings.selected));
            } catch (IOException | IllegalArgumentException e) {
                settings.selected = "";
            }
        }
    }

    public boolean recording() {
        return mode == Mode.RECORDING;
    }

    public boolean playing() {
        return mode == Mode.PLAYING;
    }

    public int triggerTicks() {
        try {
            return triggerStorage.load(TRIGGER).size();
        } catch (IOException | IllegalArgumentException e) {
            return 0;
        }
    }

    public void deleteTrigger(MinecraftClient client) {
        try {
            triggerStorage.delete(TRIGGER);
        } catch (IOException e) {
            say(client, "Could not delete the trigger recording");
        }
    }

    /** Makes a saved recording the current one. */
    public boolean select(MinecraftClient client, String id) {
        stop(client, "Stopped");
        try {
            List<Frame> loaded = storage.load(id);
            frames.clear();
            frames.addAll(loaded);
            settings.selected = id;
            settings.save();
            return true;
        } catch (IOException | IllegalArgumentException e) {
            say(client, "Could not load that recording");
            return false;
        }
    }

    public void delete(MinecraftClient client, String id) {
        try {
            if (id.equals(settings.selected)) {
                stop(client, "Stopped");
                frames.clear();
                settings.selected = "";
                settings.save();
            }
            storage.delete(id);
        } catch (IOException | IllegalArgumentException e) {
            say(client, "Could not delete that recording");
        }
    }

    public void toggleLoop(MinecraftClient client) {
        settings.loop = !settings.loop;
        settings.save();
        say(client, "Repeat " + (settings.loop ? "on" : "off"));
    }

    public void toggleRecord(MinecraftClient client) {
        if (mode == Mode.RECORDING) {
            stop(client, "Recording saved");
        } else {
            startRecording(client, false);
        }
    }

    public void startRecording(MinecraftClient client, boolean trigger) {
        stop(client, "Stopped");
        if (!ready(client)) return;
        take.clear();
        recordingTrigger = trigger;
        owner = client.player;
        mode = Mode.RECORDING;
        say(client, trigger ? "Recording the trigger. Press J to finish" : "Recording. Press J to finish");
    }

    public void togglePlay(MinecraftClient client) {
        if (mode == Mode.PLAYING) {
            stop(client, "Replay stopped");
            return;
        }
        stop(client, "Recording saved");
        if (!ready(client)) return;
        if (frames.isEmpty()) {
            say(client, "Nothing to replay. Record or select something first");
            return;
        }
        Frame first = frames.get(0);
        double away = distance(client.player, first.x(), first.y(), first.z());
        if (away > START_TOLERANCE) {
            say(client, String.format("Go to the start first: %.1f blocks away", away));
            return;
        }
        active = frames;
        triggered = false;
        touchTicks = 0;
        offsetX = offsetY = offsetZ = 0;
        index = 0;
        owner = client.player;
        lastHealth = owner.getHealth();
        mode = Mode.PLAYING;
        say(client, settings.loop ? "Replaying (repeat on)" : "Replaying");
    }

    public void stop(MinecraftClient client, String reason) {
        if (mode == Mode.IDLE) return;
        Mode was = mode;
        mode = Mode.IDLE;
        awaitingSlot = false;
        if (was == Mode.PLAYING) release(client);
        else if (!saveTake(client)) return;
        say(client, reason);
    }

    private boolean saveTake(MinecraftClient client) {
        if (take.isEmpty()) {
            say(client, "Nothing was recorded");
            return false;
        }
        String author = client.getSession().getUsername();
        try {
            if (recordingTrigger) {
                triggerStorage.save(TRIGGER, take, author);
            } else {
                settings.selected = storage.create(take, author);
                settings.save();
                frames.clear();
                frames.addAll(take);
            }
            return true;
        } catch (IOException e) {
            say(client, "Could not save the recording: " + e.getMessage());
            return false;
        }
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

    /** Runs after the game tick: hotbar slot, status line and start marker. */
    public void endTick(MinecraftClient client) {
        ClientPlayerEntity player = client.player;
        if (player == null) return;
        if (awaitingSlot) {
            int last = take.size() - 1;
            take.set(last, take.get(last).withSlot(player.getInventory().getSelectedSlot()));
            awaitingSlot = false;
        }
        clock++;
        if (quietTicks > 0) quietTicks--;
        if (settings.status && client.currentScreen == null && quietTicks == 0 && clock % 5 == 0) {
            showStatus(client, player);
        }
        if (settings.marker && clock % 15 == 0) showMarker(client, player);
    }

    private void showStatus(MinecraftClient client, ClientPlayerEntity player) {
        if (mode == Mode.RECORDING) {
            actionbar(client, "Recording " + take.size() / 20 + " secs");
        } else if (mode == Mode.PLAYING) {
            actionbar(client, (triggered ? "Trigger " : "Replaying ") + index / 20 + "/" + active.size() / 20 + " secs");
        } else if (!frames.isEmpty()) {
            Frame first = frames.get(0);
            double away = distance(player, first.x(), first.y(), first.z());
            if (away > 64) return;
            actionbar(client, away <= START_TOLERANCE ? "At the start: press K to replay"
                    : String.format("Replay start: %.1f blocks away", away));
        }
    }

    /** Glowing particles along the edges of the starting block. Only you can see them. */
    private void showMarker(MinecraftClient client, ClientPlayerEntity player) {
        List<Frame> source = mode == Mode.RECORDING ? (recordingTrigger ? List.of() : take) : frames;
        if (client.world == null || source.isEmpty()) return;
        Frame first = source.get(0);
        double x = Math.floor(first.x()), y = first.y(), z = Math.floor(first.z());
        if (distance(player, x, y, z) > 64) return;
        for (int i = 0; i <= 4; i++) {
            double t = i / 4.0;
            for (int a = 0; a <= 1; a++) {
                for (int b = 0; b <= 1; b++) {
                    glow(client, x + t, y + a, z + b);
                    glow(client, x + a, y + t, z + b);
                    glow(client, x + a, y + b, z + t);
                }
            }
        }
    }

    private static void glow(MinecraftClient client, double x, double y, double z) {
        client.world.addParticleClient(ParticleTypes.END_ROD, x, y, z, 0, 0, 0);
    }

    private void record(MinecraftClient client, ClientPlayerEntity player) {
        KeyBinding[] keys = keys(client.options);
        int held = 0;
        int[] clicks = new int[keys.length];
        for (int i = 0; i < keys.length; i++) {
            if (keys[i].isPressed()) held |= 1 << i;
            clicks[i] = ((KeyBindingAccessor) keys[i]).repeating$getTimesPressed();
        }
        take.add(new Frame(held, clicks, player.getYaw(), player.getPitch(),
                player.getInventory().getSelectedSlot(), player.getX(), player.getY(), player.getZ()));
        awaitingSlot = true;
        if (take.size() >= MAX_TICKS) stop(client, "Recording stopped at 30 minutes");
    }

    private void play(MinecraftClient client, ClientPlayerEntity player) {
        if (player.getHealth() < lastHealth) {
            stop(client, "Replay stopped: you took damage");
            return;
        }
        lastHealth = player.getHealth();

        if (settings.touchStop && !triggered) {
            touchTicks = touching(client, player) ? touchTicks + 1 : 0;
            if (touchTicks >= Math.round(settings.seconds * 20) && !onTouch(client, player)) return;
        }

        if (index >= active.size()) {
            if (triggered) {
                stop(client, "Trigger recording finished");
                return;
            }
            if (!settings.loop) {
                stop(client, "Replay finished");
                return;
            }
            Frame first = active.get(0);
            if (distance(player, first.x(), first.y(), first.z()) > START_TOLERANCE) {
                stop(client, "Repeat stopped: it did not end where it started");
                return;
            }
            index = 0;
        }

        Frame frame = active.get(index);
        if (distance(player, frame.x() + offsetX, frame.y() + offsetY, frame.z() + offsetZ) > settings.deviation) {
            stop(client, "Replay stopped: you left the recorded path");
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
        index++;
    }

    /** Returns true if playback carries on with the trigger recording. */
    private boolean onTouch(MinecraftClient client, ClientPlayerEntity player) {
        List<Frame> trigger = List.of();
        if (settings.playTrigger) {
            try {
                trigger = triggerStorage.load(TRIGGER);
            } catch (IOException | IllegalArgumentException e) {
                trigger = List.of();
            }
        }
        if (trigger.isEmpty()) {
            stop(client, "Replay stopped: player contact");
            return false;
        }
        release(client);
        Frame first = trigger.get(0);
        offsetX = player.getX() - first.x();
        offsetY = player.getY() - first.y();
        offsetZ = player.getZ() - first.z();
        active = trigger;
        index = 0;
        triggered = true;
        say(client, "Player contact: playing the trigger recording");
        return true;
    }

    private static boolean touching(MinecraftClient client, ClientPlayerEntity player) {
        return client.world != null && client.world.getPlayers().stream().anyMatch(other ->
                other != player && !other.isSpectator() && other.getBoundingBox().intersects(player.getBoundingBox()));
    }

    private static void release(MinecraftClient client) {
        for (KeyBinding key : keys(client.options)) {
            key.setPressed(false);
            ((KeyBindingAccessor) key).repeating$setTimesPressed(0);
        }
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

    private static double distance(ClientPlayerEntity player, double x, double y, double z) {
        double dx = player.getX() - x;
        double dy = player.getY() - y;
        double dz = player.getZ() - z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static void actionbar(MinecraftClient client, String message) {
        if (client.player != null) client.player.sendMessage(Text.literal(message), true);
    }

    /** An event message, which the status line leaves on screen for a few seconds. */
    private void say(MinecraftClient client, String message) {
        quietTicks = 60;
        actionbar(client, message);
    }
}
