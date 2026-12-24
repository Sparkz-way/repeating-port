package port.repeating;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/** Saves recordings as plain text files, one tick per line. */
public final class Storage {
    private final Path dir;

    public Storage(Path dir) {
        this.dir = dir;
    }

    private Path file(String name) {
        if (!name.matches("[A-Za-z0-9_-]{1,40}")) {
            throw new IllegalArgumentException("Use only letters, numbers, _ and - in names");
        }
        return dir.resolve(name + ".rec");
    }

    public void save(String name, List<Frame> frames) throws IOException {
        Path target = file(name);
        Files.createDirectories(dir);
        Files.write(target, frames.stream().map(Frame::serialize).toList());
    }

    public List<Frame> load(String name) throws IOException {
        return Files.readAllLines(file(name)).stream().map(Frame::parse).toList();
    }

    public boolean exists(String name) {
        return Files.exists(file(name));
    }

    /** Refuses to overwrite another recording. */
    public void rename(String from, String to) throws IOException {
        Files.move(file(from), file(to));
    }

    public void delete(String name) throws IOException {
        Files.delete(file(name));
    }

    public List<String> list() throws IOException {
        if (!Files.isDirectory(dir)) return List.of();
        try (Stream<Path> files = Files.list(dir)) {
            return files.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".rec"))
                    .map(n -> n.substring(0, n.length() - 4)).sorted().toList();
        }
    }
}
