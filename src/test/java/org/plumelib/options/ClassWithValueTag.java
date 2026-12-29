package org.plumelib.options;

/**
 * An input to {@link OptionsDoclet}, with uses of the {@code @value} tag.
 *
 * <p>Qualified: {@value org.plumelib.options.ClassWithValueTag#LIMIT}.
 *
 * <p>Relative: {@value #EMAIL}.
 *
 * <p>Variable: {@value #variable}.
 *
 * <p>Formatted: {@value %x #LIMIT}.
 */
public final class ClassWithValueTag {

  /** Do not instantiate. */
  private ClassWithValueTag() {
    throw new Error("Do not instantiate");
  }

  /** An integer constant. */
  public static final int LIMIT = 5;

  /** A string constant that contains HTML special characters and an at sign. */
  public static final String EMAIL = "<a@b>";

  /** A field that is not a constant. */
  public static int variable = 6;

  /** An enum whose constant's Javadoc refers to a field of the enum. */
  public enum Size {
    /** Enum constant: {@value #WIDTH}. */
    SMALL;

    /** The width. */
    public static final int WIDTH = 7;
  }

  /** The size. */
  @Option("The size")
  public static Size size = Size.SMALL;
}
