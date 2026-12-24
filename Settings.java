package port.repeating;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Options for the player overlap trigger. */
public final class Settings {
    public static final double MIN_SECONDS = 0.5;
    public static final double MAX_SECONDS = 30;

    private final Path file;
    public boolean enabled;
    public double seconds = 3;
    public String recording = "";

    public Settings(Path file) {
        this.file = file;
        if (!Files.exists(file)) return;
        try (Reader in = Files.newBufferedReader(file)) {
            Properties p = new Properties();
            p.load(in);
            enabled = Boolean.parseBoolean(p.getProperty("enabled"));
            seconds = clamp(Double.parseDouble(p.getProperty("seconds", "3")));
            recording = p.getProperty("recording", "");
        } catch (IOException | IllegalArgumentException e) {
            enabled = false;
        }
    }

    public static double clamp(double value) {
        return Math.max(MIN_SECONDS, Math.min(MAX_SECONDS, value));
    }

    public void save() {
        Properties p = new Properties();
        p.setProperty("enabled", Boolean.toString(enabled));
        p.setProperty("seconds", Double.toString(seconds));
        p.setProperty("recording", recording);
        try {
            Files.createDirectories(file.getParent());
            try (Writer out = Files.newBufferedWriter(file)) {
                p.store(out, null);
            }
        } catch (IOException e) {
            System.err.println("Could not save settings: " + e.getMessage());
        }
    }
}
