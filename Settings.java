package port.repeating;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public final class Settings {
    public static final double MIN_SECONDS = 0.5, MAX_SECONDS = 30;
    public static final double MIN_DEVIATION = 0.5, MAX_DEVIATION = 10;

    private final Path file;
    public boolean loop;
    public boolean marker = true;
    public boolean status = true;
    public boolean touchStop;
    public boolean playTrigger = true;
    public double seconds = 3;
    public double deviation = 2;
    public String selected = "";

    public Settings(Path file) {
        this.file = file;
        if (!Files.exists(file)) return;
        try (Reader in = Files.newBufferedReader(file)) {
            Properties p = new Properties();
            p.load(in);
            loop = flag(p, "loop", loop);
            marker = flag(p, "marker", marker);
            status = flag(p, "status", status);
            // "enabled" is the name used by version 2
            touchStop = flag(p, "touchStop", flag(p, "enabled", false));
            playTrigger = flag(p, "playTrigger", playTrigger);
            seconds = seconds(Double.parseDouble(p.getProperty("seconds", "3")));
            deviation = deviation(Double.parseDouble(p.getProperty("deviation", "2")));
            selected = p.getProperty("selected", "");
        } catch (IOException | IllegalArgumentException e) {
            System.err.println("Could not read settings: " + e.getMessage());
        }
    }

    private static boolean flag(Properties p, String key, boolean fallback) {
        return Boolean.parseBoolean(p.getProperty(key, Boolean.toString(fallback)));
    }

    public static double seconds(double value) {
        return Math.max(MIN_SECONDS, Math.min(MAX_SECONDS, value));
    }

    public static double deviation(double value) {
        return Math.max(MIN_DEVIATION, Math.min(MAX_DEVIATION, value));
    }

    public void save() {
        Properties p = new Properties();
        p.setProperty("loop", Boolean.toString(loop));
        p.setProperty("marker", Boolean.toString(marker));
        p.setProperty("status", Boolean.toString(status));
        p.setProperty("touchStop", Boolean.toString(touchStop));
        p.setProperty("playTrigger", Boolean.toString(playTrigger));
        p.setProperty("seconds", Double.toString(seconds));
        p.setProperty("deviation", Double.toString(deviation));
        p.setProperty("selected", selected);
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
