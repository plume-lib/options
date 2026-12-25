package org.plumelib.options;

/** A class with an enum option whose constants have Javadoc comments; used by TestOptionsDoclet. */
public class ClassWithDocumentedEnum {

  /** Do not instantiate. */
  private ClassWithDocumentedEnum() {
    throw new Error("do not instantiate");
  }

  /** A color. */
  public enum Color {
    /** The color of a tomato that is not {@linkplain #GREEN unripe}. */
    RED,
    /**
     * The color of grass.
     *
     * <p>Also the color of leaves, but not of a <a href="#RED"><em>ripe</em> tomato</a>.
     *
     * <p>See <a href="https://example.com/">an example</a>.
     *
     * @since 1.0
     */
    GREEN,
    // This constant intentionally has no Javadoc comment.
    BLUE
  }

  /** The color of the output. */
  @Option("The color of the output")
  public static Color color = Color.RED;
}
