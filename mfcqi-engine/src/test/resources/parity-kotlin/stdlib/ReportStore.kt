package reports

import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate
import java.util.logging.Logger

/** Stores rendered reports on disk. */
class ReportStore(private val root: Path, private val renderer: Renderer) {
  private val logger = Logger.getLogger("reports")

  /** Render and save a report. */
  fun save(name: String, day: LocalDate, rows: List<String>): Path {
    val target = pathFor(name, day)
    Files.writeString(target, renderer.render(rows))
    logger.info("saved " + target)
    return target
  }

  /** Load a saved report. */
  fun load(name: String, day: LocalDate): String {
    val target = pathFor(name, day)
    if (!Files.exists(target)) {
      throw IllegalArgumentException("missing report")
    }
    return Files.readString(target)
  }

  private fun pathFor(name: String, day: LocalDate): Path {
    return root.resolve(name + "-" + day)
  }
}
