package port.repeating;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** Recordings as text files: a few "#" header lines, then one tick per line. */
public final class Storage {
    public record Entry(String id, String name, String author, String date, long modified) {
    }

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MM.dd.yyyy HH:mm:ss");
    private final Path dir;

    public Storage(Path dir) {
        this.dir = dir;
    }

    private Path file(String id) {
        if (!id.matches("[A-Za-z0-9_-]{1,40}")) throw new IllegalArgumentException("Bad recording id");
        return dir.resolve(id + ".rec");
    }

    public static String now() {
        return LocalDateTime.now().format(DATE);
    }

    /** Saves under a new id and returns it. */
    public String create(List<Frame> frames, String author) throws IOException {
        long stamp = System.currentTimeMillis();
        while (Files.exists(file("r" + stamp))) stamp++;
        String id = "r" + stamp;
        write(id, "Unnamed record", author, now(), frames.stream().map(Frame::serialize).toList());
        return id;
    }

    public void save(String id, List<Frame> frames, String author) throws IOException {
        write(id, id, author, now(), frames.stream().map(Frame::serialize).toList());
    }

    private void write(String id, String name, String author, String date, List<String> ticks) throws IOException {
        List<String> lines = new ArrayList<>(List.of("#name=" + name, "#author=" + author, "#date=" + date));
        lines.addAll(ticks);
        Files.createDirectories(dir);
        Path temp = dir.resolve(id + ".tmp");
        Files.write(temp, lines);
        Files.move(temp, file(id), StandardCopyOption.REPLACE_EXISTING);
    }

    public List<Frame> load(String id) throws IOException {
        if (!Files.exists(file(id))) return List.of();
        return Files.readAllLines(file(id)).stream().filter(l -> !l.startsWith("#") && !l.isBlank())
                .map(Frame::parse).toList();
    }

    public void rename(String id, String name) throws IOException {
        Entry old = entry(id);
        write(id, name.replaceAll("[\\r\\n]", " "), old.author(), old.date(),
                Files.readAllLines(file(id)).stream().filter(l -> !l.startsWith("#")).toList());
        // renaming must not move the recording up the list
        Files.setLastModifiedTime(file(id), java.nio.file.attribute.FileTime.fromMillis(old.modified()));
    }

    public void delete(String id) throws IOException {
        Files.deleteIfExists(file(id));
    }

    /** Reads the header. Files from older versions have none, so the file name and time are used. */
    private Entry entry(String id) throws IOException {
        long modified = Files.getLastModifiedTime(file(id)).toMillis();
        String name = id;
        String author = "unknown";
        String date = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(modified), ZoneId.systemDefault()).format(DATE);
        try (var reader = Files.newBufferedReader(file(id))) {
            String line;
            while ((line = reader.readLine()) != null && line.startsWith("#")) {
                if (line.startsWith("#name=")) name = line.substring(6);
                if (line.startsWith("#author=")) author = line.substring(8);
                if (line.startsWith("#date=")) date = line.substring(6);
            }
        }
        return new Entry(id, name, author, date, modified);
    }

    /** Newest first. */
    public List<Entry> list() throws IOException {
        if (!Files.isDirectory(dir)) return List.of();
        List<Entry> entries = new ArrayList<>();
        try (Stream<Path> files = Files.list(dir)) {
            for (Path p : files.toList()) {
                String file = p.getFileName().toString();
                if (file.matches("[A-Za-z0-9_-]{1,40}\\.rec")) entries.add(entry(file.substring(0, file.length() - 4)));
            }
        }
        entries.sort(Comparator.comparingLong(Entry::modified).reversed().thenComparing(Entry::id));
        return entries;
    }
}
