package reports;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.logging.Logger;

/** Stores rendered reports on disk. */
public class ReportStore {
  private static final Logger LOGGER = Logger.getLogger("reports");

  private final Path root;
  private final Renderer renderer;

  /** Creates a store. */
  public ReportStore(Path root, Renderer renderer) {
    this.root = root;
    this.renderer = renderer;
  }

  /** Render and save a report. */
  public Path save(String name, LocalDate day, List<String> rows) throws IOException {
    Path target = pathFor(name, day);
    Files.writeString(target, renderer.render(rows));
    LOGGER.info("saved " + target);
    return target;
  }

  /** Load a saved report. */
  public String load(String name, LocalDate day) throws IOException {
    Path target = pathFor(name, day);
    if (!Files.exists(target)) {
      throw new IllegalArgumentException("missing report");
    }
    return Files.readString(target);
  }

  private Path pathFor(String name, LocalDate day) {
    return root.resolve(name + "-" + day);
  }
}
