package org.plumelib.options;

/** An input to {@link OptionsDoclet}: an option whose Javadoc comment has only a block tag. */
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
}
