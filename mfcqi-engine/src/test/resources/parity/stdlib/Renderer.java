package reports;

import java.util.List;

/** Renders rows as text. */
public class Renderer {
  private final String separator;

  /** Creates a renderer. */
  public Renderer(String separator) {
    this.separator = separator;
  }

  /** Join rows, skipping blanks. */
  public String render(List<String> rows) {
    String result = "";
    for (String row : rows) {
      if (!row.isEmpty()) {
        result += row + separator;
      }
    }
    return result;
  }
}
