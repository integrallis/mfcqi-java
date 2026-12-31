package reports

/** Renders rows as text. */
class Renderer(private val separator: String) {
  /** Join rows, skipping blanks. */
  fun render(rows: List<String>): String {
    var result = ""
    for (row in rows) {
      if (!row.isEmpty()) {
        result += row + separator
      }
    }
    return result
  }
}
