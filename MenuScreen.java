package port.repeating;

import java.io.IOException;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

/** Manage saved recordings and the player overlap trigger. */
public final class MenuScreen extends Screen {
    private static final int PER_PAGE = 4;

    private final Macro macro;
    private final Settings settings;
    private final Storage storage;

    private String selected = "";
    private String typed = "";
    private String status = "Click a recording to select it";
    /** The action waiting for a second click, such as a delete. */
    private String confirm = "";
    private int page;

    public MenuScreen(Macro macro, Settings settings, Storage storage) {
        super(Text.literal("Repeating Mod"));
        this.macro = macro;
        this.settings = settings;
        this.storage = storage;
    }

    @Override
    protected void init() {
        int x = width / 2 - 110;
        int y = Math.max(28, height / 2 - 100);

        TextFieldWidget name = new TextFieldWidget(textRenderer, x, y, 220, 18, Text.literal("Recording name"));
        name.setMaxLength(40);
        name.setText(typed);
        name.setChangedListener(text -> {
            typed = text;
            confirm = "";
        });
        addDrawableChild(name);

        button("Load", x, y + 22, 52, this::load);
        button("Save", x + 56, y + 22, 52, this::save);
        button("Rename", x + 112, y + 22, 52, this::rename);
        button("Delete", x + 168, y + 22, 52, this::delete);

        List<String> names = names();
        int pages = Math.max(1, (names.size() + PER_PAGE - 1) / PER_PAGE);
        page = Math.min(page, pages - 1);
        for (int i = 0; i < PER_PAGE; i++) {
            int n = page * PER_PAGE + i;
            if (n >= names.size()) break;
            String entry = names.get(n);
            String label = entry.equals(selected) ? "> " + entry + " <" : entry;
            button(label, x, y + 46 + i * 20, 220, () -> {
                selected = entry;
                typed = entry;
                confirm = "";
                status = "Selected " + entry;
            });
        }
        button("<", x, y + 128, 40, () -> page = Math.max(0, page - 1));
        button("Page " + (page + 1) + "/" + pages, x + 44, y + 128, 132, () -> page = (page + 1) % pages);
        button(">", x + 180, y + 128, 40, () -> page = Math.min(pages - 1, page + 1));

        button("Trigger: " + (settings.enabled ? "ON" : "OFF"), x, y + 152, 90,
                () -> settings.enabled = !settings.enabled);
        String then = settings.recording.isEmpty() ? "none" : settings.recording;
        button("Then play: " + then, x + 94, y + 152, 126, () -> {
            if (selected.isEmpty()) {
                status = "Select a recording first";
            } else {
                settings.recording = selected;
                status = selected + " will play on overlap";
            }
        });

        double range = Settings.MAX_SECONDS - Settings.MIN_SECONDS;
        addDrawableChild(new SliderWidget(x, y + 174, 220, 20, Text.empty(),
                (settings.seconds - Settings.MIN_SECONDS) / range) {
            {
                updateMessage();
            }

            @Override
            protected void updateMessage() {
                setMessage(Text.literal("Overlap time: " + settings.seconds + "s"));
            }

            @Override
            protected void applyValue() {
                // half-second steps
                settings.seconds = Settings.clamp(Math.round((Settings.MIN_SECONDS + value * range) * 2) / 2.0);
            }
        });

        button("Loop: " + (macro.looping() ? "ON" : "OFF"), x, y + 198, 108, () -> macro.toggleLoop(client));
        addDrawableChild(ButtonWidget.builder(Text.literal("Done"), b -> close())
                .dimensions(x + 112, y + 198, 108, 18).build());
    }

    /** Runs the action, then rebuilds the screen so labels stay current. */
    private void button(String label, int x, int y, int w, Runnable action) {
        addDrawableChild(ButtonWidget.builder(Text.literal(label), b -> {
            action.run();
            clearAndInit();
        }).dimensions(x, y, w, 18).build());
    }

    private void load() {
        if (selected.isEmpty()) {
            status = "Select a recording first";
            return;
        }
        attempt(() -> {
            macro.replaceFrames(client, storage.load(selected));
            status = "Loaded " + selected + ". Close this and press K";
        });
    }

    private void save() {
        attempt(() -> {
            if (macro.frameCount() == 0) {
                status = "Nothing recorded yet";
            } else if (storage.exists(typed) && !confirm.equals("save " + typed)) {
                confirm = "save " + typed;
                status = "Click Save again to overwrite " + typed;
            } else {
                storage.save(typed, macro.frames());
                selected = typed;
                confirm = "";
                status = "Saved " + typed;
            }
        });
    }

    private void rename() {
        if (selected.isEmpty()) {
            status = "Select a recording first";
            return;
        }
        attempt(() -> {
            if (typed.equals(selected)) {
                status = "Type the new name in the box first";
            } else if (storage.exists(typed)) {
                status = "That name is already used";
            } else {
                storage.rename(selected, typed);
                if (settings.recording.equals(selected)) settings.recording = typed;
                status = "Renamed to " + typed;
                selected = typed;
            }
        });
    }

    private void delete() {
        if (selected.isEmpty()) {
            status = "Select a recording first";
            return;
        }
        if (!confirm.equals("delete " + selected)) {
            confirm = "delete " + selected;
            status = "Click Delete again to remove " + selected;
            return;
        }
        attempt(() -> {
            storage.delete(selected);
            if (settings.recording.equals(selected)) settings.recording = "";
            status = "Deleted " + selected;
            selected = "";
            typed = "";
            confirm = "";
        });
    }

    private interface FileAction {
        void run() throws IOException;
    }

    private void attempt(FileAction action) {
        try {
            action.run();
        } catch (IOException | IllegalArgumentException e) {
            status = "Failed: " + e.getMessage();
        }
    }

    private List<String> names() {
        try {
            return storage.list();
        } catch (IOException e) {
            status = "Failed to read recordings";
            return List.of();
        }
    }

    @Override
    public void removed() {
        settings.save();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        int y = Math.max(28, height / 2 - 100);
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, y - 24, 0xFFFFFFFF);
        context.drawCenteredTextWithShadow(textRenderer, Text.literal(status), width / 2, y - 12, 0xFFFFFF55);
    }
}
