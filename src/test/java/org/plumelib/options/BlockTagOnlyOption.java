package org.plumelib.options;

/** An input to {@link OptionsDoclet}: each option's Javadoc comment has only a block tag. */
public final class BlockTagOnlyOption {

  /** Do not instantiate. */
  private BlockTagOnlyOption() {
    throw new Error("Do not instantiate");
  }

  /**
   * @see String
   */
  @Option("Set the timeout (> 0)")
  public static int timeout = 5;

  /**
   * @see String
   */
  @Option("Read each file that matches a glob such as src/**/*.java")
  public static String glob = "test/**/*.java";

  /**
   * @see String
   */
  @Option(
      "Permit comment terminators such as"
          + " */ */ */ */ */ */ */ */ */ */ */ */ */ */ */ */ */ */ */ */ */ */ */ */ */ */ */ */")
  public static int terminators = 0;
}
