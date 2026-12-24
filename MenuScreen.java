package port.repeating;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

/** Controls on the left, saved recordings on the right. */
public final class MenuScreen extends Screen {
    private static final int LEFT_WIDTH = 160, RIGHT_WIDTH = 232, ENTRY = 48;

    private final Macro macro;
    private final Settings settings;
    private final Storage storage;
    /** Names typed but not yet written to disk. */
    private final Map<String, String> renamed = new HashMap<>();
    private List<Storage.Entry> entries = List.of();
    private String confirmDelete = "";
    private int scroll;
    private int visible = 1;

    public MenuScreen(Macro macro, Settings settings, Storage storage) {
        super(Text.literal("Repeating Mod"));
        this.macro = macro;
        this.settings = settings;
        this.storage = storage;
    }

    private int left() {
        return width / 2 - 200;
    }

    private int right() {
        return width / 2 - 32;
    }

    private int top() {
        return Math.max(4, height / 2 - 100);
    }

    @Override
    protected void init() {
        flush();
        try {
            entries = storage.list();
        } catch (IOException e) {
            entries = List.of();
        }
        visible = Math.max(1, (height - top() - 4) / ENTRY);
        scroll = Math.max(0, Math.min(scroll, entries.size() - visible));
        initControls(left(), top());
        for (int i = 0; i < visible && scroll + i < entries.size(); i++) {
            initEntry(entries.get(scroll + i), right(), top() + i * ENTRY);
        }
    }

    private void initControls(int x, int y) {
        press(macro.recording() ? "Stop record" : "Start record", x, y, LEFT_WIDTH, () -> {
            close();
            macro.toggleRecord(client);
        });
        button((settings.loop ? "Repeat: ON" : "Repeat: OFF"), x, y + 20, LEFT_WIDTH,
                () -> macro.toggleLoop(client));
        button("Start marker: " + onOff(settings.marker), x, y + 40, LEFT_WIDTH,
                () -> settings.marker = !settings.marker);
        button("Status text: " + onOff(settings.status), x, y + 60, LEFT_WIDTH,
                () -> settings.status = !settings.status);
        button("Stop on touch: " + onOff(settings.touchStop), x, y + 80, LEFT_WIDTH,
                () -> settings.touchStop = !settings.touchStop);
        slider(x, y + 100, "Touch time: ", "s", Settings.MIN_SECONDS, Settings.MAX_SECONDS, settings.seconds,
                v -> settings.seconds = Settings.seconds(v));
        button("Play trigger after: " + onOff(settings.playTrigger), x, y + 120, LEFT_WIDTH,
                () -> settings.playTrigger = !settings.playTrigger);

        int ticks = macro.triggerTicks();
        press(ticks == 0 ? "Record trigger" : "Re-record trigger (" + (ticks + 19) / 20 + "s)", x, y + 140,
                ticks == 0 ? LEFT_WIDTH : LEFT_WIDTH - 20, () -> {
                    close();
                    macro.startRecording(client, true);
                });
        if (ticks > 0) button("X", x + LEFT_WIDTH - 18, y + 140, 18, () -> macro.deleteTrigger(client));

        slider(x, y + 160, "Max deviation: ", " blocks", Settings.MIN_DEVIATION, Settings.MAX_DEVIATION,
                settings.deviation, v -> settings.deviation = Settings.deviation(v));
    }

    private void initEntry(Storage.Entry entry, int x, int y) {
        String id = entry.id();
        TextFieldWidget name = new TextFieldWidget(textRenderer, x + 4, y + 4, 152, 14, Text.literal("Name"));
        name.setMaxLength(32);
        name.setText(renamed.getOrDefault(id, entry.name()));
        name.setChangedListener(text -> renamed.put(id, text));
        addDrawableChild(name);

        int bx = x + 160;
        small(confirmDelete.equals(id) ? "Sure?" : "Delete", bx, y + 2, () -> {
            if (confirmDelete.equals(id)) {
                renamed.remove(id);
                macro.delete(client, id);
                confirmDelete = "";
            } else {
                confirmDelete = id;
            }
        });
        small(id.equals(settings.selected) ? "Selected" : "Select", bx, y + 17, () -> {
            flush();
            macro.select(client, id);
        });
        addDrawableChild(ButtonWidget.builder(Text.literal("Start"), b -> {
            flush();
            close();
            if (macro.select(client, id)) macro.togglePlay(client);
        }).dimensions(bx, y + 32, 68, 14).build());
    }

    private static String onOff(boolean on) {
        return on ? "ON" : "OFF";
    }

    /** A button that leaves this screen, so nothing is rebuilt afterwards. */
    private void press(String label, int x, int y, int w, Runnable action) {
        addDrawableChild(ButtonWidget.builder(Text.literal(label), b -> action.run()).dimensions(x, y, w, 18).build());
    }

    /** A button that changes something and then redraws the menu. */
    private void button(String label, int x, int y, int w, Runnable action) {
        press(label, x, y, w, () -> {
            action.run();
            clearAndInit();
        });
    }

    private void small(String label, int x, int y, Runnable action) {
        addDrawableChild(ButtonWidget.builder(Text.literal(label), b -> {
            action.run();
            clearAndInit();
        }).dimensions(x, y, 68, 14).build());
    }

    private interface Setter {
        void set(double value);
    }

    /** A slider in half steps. */
    private void slider(int x, int y, String label, String unit, double min, double max, double start, Setter setter) {
        addDrawableChild(new SliderWidget(x, y, LEFT_WIDTH, 18, Text.literal(label + start + unit),
                (start - min) / (max - min)) {
            @Override
            protected void updateMessage() {
                setMessage(Text.literal(label + snapped() + unit));
            }

            @Override
            protected void applyValue() {
                setter.set(snapped());
            }

            private double snapped() {
                return Math.round((min + value * (max - min)) * 2) / 2.0;
            }
        });
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        int next = Math.max(0, Math.min(scroll - (int) Math.signum(vertical), entries.size() - visible));
        if (mouseX >= right() && next != scroll) {
            scroll = next;
            clearAndInit();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
    }

    private void flush() {
        renamed.forEach((id, name) -> {
            try {
                if (!name.isBlank()) storage.rename(id, name);
            } catch (IOException | IllegalArgumentException e) {
                System.err.println("Could not rename: " + e.getMessage());
            }
        });
        renamed.clear();
    }

    @Override
    public void removed() {
        flush();
        settings.save();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        int x = right();
        int shown = Math.min(visible, entries.size() - scroll);
        for (int i = 0; i < shown; i++) {
            int y = top() + i * ENTRY;
            boolean chosen = entries.get(scroll + i).id().equals(settings.selected);
            context.fill(x, y, x + RIGHT_WIDTH, y + ENTRY - 1, chosen ? 0xE0606060 : 0xC0202020);
        }
        super.render(context, mouseX, mouseY, delta);
        for (int i = 0; i < shown; i++) {
            Storage.Entry entry = entries.get(scroll + i);
            int y = top() + i * ENTRY;
            context.drawTextWithShadow(textRenderer, "At: " + entry.date(), x + 4, y + 22, 0xFFC0C0C0);
            context.drawTextWithShadow(textRenderer, "Author: " + entry.author(), x + 4, y + 34, 0xFFC0C0C0);
        }
        if (entries.isEmpty()) {
            context.drawTextWithShadow(textRenderer, "Press Start record to add one", x + 8, top() + 6, 0xFFFFFFFF);
        } else if (entries.size() > visible) {
            // scroll bar
            int track = visible * ENTRY;
            int bar = Math.max(8, track * visible / entries.size());
            int barY = top() + (track - bar) * scroll / (entries.size() - visible);
            context.fill(x + RIGHT_WIDTH + 2, barY, x + RIGHT_WIDTH + 6, barY + bar, 0xFFC0C0C0);
        }
    }
}
