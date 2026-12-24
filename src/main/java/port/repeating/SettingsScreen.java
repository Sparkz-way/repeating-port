package port.repeating;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.text.Text;

public final class SettingsScreen extends Screen {
    private final Settings settings;
    private final Storage storage;

    public SettingsScreen(Settings settings, Storage storage) {
        super(Text.literal("Player overlap trigger"));
        this.settings = settings;
        this.storage = storage;
    }

    @Override
    protected void init() {
        int x = width / 2 - 100;
        int y = height / 2 - 50;

        addDrawableChild(ButtonWidget.builder(enabledText(), button -> {
            settings.enabled = !settings.enabled;
            button.setMessage(enabledText());
        }).dimensions(x, y, 200, 20).build());

        double range = Settings.MAX_SECONDS - Settings.MIN_SECONDS;
        addDrawableChild(new SliderWidget(x, y + 24, 200, 20, Text.empty(),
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

        addDrawableChild(ButtonWidget.builder(recordingText(), button -> {
            List<String> names = names();
            if (!names.isEmpty()) {
                settings.recording = names.get((names.indexOf(settings.recording) + 1) % names.size());
            }
            button.setMessage(recordingText());
        }).dimensions(x, y + 48, 200, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("Done"), button -> close())
                .dimensions(x, y + 80, 200, 20).build());
    }

    private Text enabledText() {
        return Text.literal("Trigger: " + (settings.enabled ? "ON" : "OFF"));
    }

    private Text recordingText() {
        if (names().isEmpty()) return Text.literal("No saved recordings yet");
        return Text.literal("Then play: " + (settings.recording.isEmpty() ? "(click to pick)" : settings.recording));
    }

    private List<String> names() {
        try {
            return storage.list();
        } catch (IOException e) {
            return new ArrayList<>();
        }
    }

    @Override
    public void removed() {
        settings.save();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, height / 2 - 70, 0xFFFFFFFF);
    }
}
