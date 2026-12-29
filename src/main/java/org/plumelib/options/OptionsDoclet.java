// The five files
//   Option.java
//   OptionGroup.java
//   Options.java
//   Unpublicized.java
//   OptionsDoclet.java
// together comprise the implementation of command-line processing.

package org.plumelib.options;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.sun.source.doctree.AttributeTree;
import com.sun.source.doctree.DocCommentTree;
import com.sun.source.doctree.DocTree;
import com.sun.source.doctree.EndElementTree;
import com.sun.source.doctree.LinkTree;
import com.sun.source.doctree.LiteralTree;
import com.sun.source.doctree.ReferenceTree;
import com.sun.source.doctree.SeeTree;
import com.sun.source.doctree.StartElementTree;
import com.sun.source.doctree.SummaryTree;
import com.sun.source.doctree.TextTree;
import com.sun.source.doctree.ValueTree;
import com.sun.source.util.DocTreePath;
import com.sun.source.util.DocTrees;
import com.sun.source.util.SimpleDocTreeVisitor;
import com.sun.source.util.TreePath;
import io.github.classgraph.ClassGraph;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.UncheckedIOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.net.URI;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Formatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.PackageElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.tools.Diagnostic;
import jdk.javadoc.doclet.Doclet;
import jdk.javadoc.doclet.DocletEnvironment;
import jdk.javadoc.doclet.Reporter;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.apache.commons.text.StringEscapeUtils;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.RequiresNonNull;
import org.checkerframework.checker.signature.qual.BinaryName;
import org.checkerframework.checker.signature.qual.FullyQualifiedName;
import org.checkerframework.checker.signedness.qual.Signed;
import org.plumelib.reflection.Signatures;

/**
 * Generates HTML documentation of command-line options, for use in a manual or in a Javadoc class
 * comment. Works with the {@link org.plumelib.options.Options} class.
 *
 * <p><b>Usage</b>
 *
 * <p>This doclet is typically invoked with:
 *
 * <pre>javadoc -quiet -doclet org.plumelib.options.OptionsDoclet [doclet options] [java files]
 * </pre>
 *
 * <p>You must specify a docletpath to Javadoc, and it needs to include the class files for the
 * documented classes.
 *
 * <p><b>Doclet Options</b>
 *
 * <p>The following doclet options are supported:
 *
 * <ul>
 *   <li><b>-docfile</b> <i>file</i> When specified, this doclet reads <i>file</i> and replaces
 *       everything between the two lines
 *       <pre>&lt;!-- start options doc (DO NOT EDIT BY HAND) --&gt;</pre>
 *       and
 *       <pre>&lt;!-- end options doc --&gt;</pre>
 *       in <i>file</i> with the options documentation. By default, produces output to standard out
 *       without modifying <i>file</i>; see <span style="white-space: nowrap;">{@code
 *       -outfile}</span> and <span style="white-space: nowrap;">{@code -i}</span> to output
 *       elsewhere or to edit <i>file</i> in place.
 *   <li><b>-outfile</b> <i>file</i> The destination for the output (the default is standard out).
 *       If both <span style="white-space: nowrap;">{@code -outfile}</span> and <span
 *       style="white-space: nowrap;">{@code -docfile}</span> are specified, they must be different
 *       (but see the <span style="white-space: nowrap;">{@code -i}</span> option). When <span
 *       style="white-space: nowrap;">{@code -d}</span> is used, the output is written to a file
 *       with the given name relative to that destination directory.
 *   <li><b>-d</b> <i>directory</i> The destination directory for the output file. Only used if
 *       <span style="white-space: nowrap;">{@code -outfile}</span> is used, in which case the file
 *       is written in this directory.
 *   <li><b>-i</b> Specifies that the docfile should be edited in-place. This option can only be
 *       used if the <span style="white-space: nowrap;">{@code -docfile}</span> option is used, and
 *       may not be used at the same time as the <span style="white-space: nowrap;">{@code
 *       -outfile}</span> option.
 *   <li><b>-format</b> <i>format</i> This option sets the output format of this doclet. Currently,
 *       the following values for <i>format</i> are supported. For each value, the output omits each
 *       block tag, such as {@code @see} or {@code @since}, in the Javadoc of an option.
 *       <ul>
 *         <li><b>javadoc</b> When this format is specified, the output of this doclet is formatted
 *             as a Javadoc comment, with "*" at the beginning of each line and (when used with the
 *             <span style="white-space: nowrap;">{@code -docfile}</span> option) using appropriate
 *             indentation. Each inline {@code @link} tag in the Javadoc input is left untouched.
 *         <li><b>html</b> This format outputs HTML for general-purpose use, meaning each inline
 *             {@code @link} tag in the Javadoc input is suitably replaced by HTML. This is the
 *             default output format and need not be specified explicitly.
 *       </ul>
 *   <li><b>-classdoc</b> When specified, the output of this doclet includes the class documentation
 *       of the first class specified on the command-line.
 *   <li><b>-singledash</b> When specified, {@link
 *       org.plumelib.options.Options#setUseSingleDash(boolean) setUseSingleDash(true)} is called on
 *       the underlying instance of Options used to generate documentation.
 * </ul>
 *
 * <p><b>Examples</b>
 *
 * <p>Search for "OptionsDoclet" in the buildfiles for <a
 * href="https://types.cs.washington.edu/plume-lib/api/plume/Lookup.html#command-line-options">Lookup</a>,
 * <a href="https://randoop.github.io/randoop/manual/#command-line-options">Randoop</a>, and <a
 * href="https://types.cs.washington.edu/javari/javarifier/#command-line-opts">Javarifier</a>.
 *
 * <p><b>Requirements</b>
 *
 * <p>Classes passed to OptionsDoclet that have {@code @}{@link org.plumelib.options.Option}
 * annotations on non-static fields should have a nullary (no-argument) constructor. The nullary
 * constructor may be private or public. This is required because an object instance is needed to
 * get the default value of a non-static field. It is cleaner to require a nullary constructor
 * instead of trying to guess arguments to pass to another constructor.
 *
 * <p><b>Hiding default value strings</b>
 *
 * <p>By default, the documentation generated by OptionsDoclet includes a default value string for
 * each option, in square brackets after the option's description, similar to the usage messages
 * generated by {@link org.plumelib.options.Options#usage(String...)}. To omit the default value for
 * an option that has a system-dependent default, set the {@link
 * org.plumelib.options.Option#noDocDefault} field to {@code true}:
 *
 * <pre>
 * &#47;**
 *  * &lt;other stuff...&gt;  This option defaults to the system timezone.
 *  *&#47;
 * &#64;Option(value="&lt;timezone&gt; Set the timezone", noDocDefault=true)
 * public static String timezone = TimeZone.getDefault().getID();</pre>
 *
 * <p>Suppose that HTML documentation is generated in Chicago. Without {@code noDocDefault}, the
 * HTML documentation would state that the default time zone is {@code "America/Chicago"}, which is
 * incorrect for users elsewhere. Using {@code noDocDefault} keeps the HTML documentation
 * system-agnostic.
 *
 * <p><b>Unpublicized options</b>
 *
 * <p>The generated HTML documentation omits {@code @}{@link Unpublicized} options. It includes
 * unpublicized option groups if they contain any publicized options.
 *
 * <p><b>Markdown comments</b>
 *
 * <p>This doclet does not support Markdown documentation comments, each line of which starts with
 * {@code ///}. The output contains the Markdown syntax of such a comment, such as {@code **bold**},
 * rather than the equivalent HTML. The output also contains each link in the comment, even a link
 * to an anchor that does not exist in the output. Use a traditional Javadoc comment instead.
 *
 * <p><b>Troubleshooting</b>
 *
 * <p>If you get an error such as "{@code ARGH! @Option}", then you are using a buggy version of
 * gjdoc, the GNU Classpath implementation of Javadoc. To avoid the problem, upgrade or use a
 * different Javadoc implementation.
 *
 * @see org.plumelib.options.Option
 * @see org.plumelib.options.Options
 * @see org.plumelib.options.OptionGroup
 * @see org.plumelib.options.Unpublicized
 */

// This doesn't itself use org.plumelib.options.Options for its command-line option processing
// because Doclet has a different way of processing command-line options.
@SuppressWarnings("PMD.BooleanGetMethodName")
public class OptionsDoclet implements Doclet {

  /** The system-specific line separator. */
  private static final String LINE_SEPARATOR = System.lineSeparator();

  /**
   * Matches a token that helps to determine the extent of a block: a start tag or an end tag of a
   * {@code <ul>} or {@code <pre>}, the beginning of an inline {@code {@code}} or {@code {@literal}}
   * Javadoc tag, or a curly brace.
   */
  private static final Pattern BLOCK_TOKEN =
      Pattern.compile("</?(?i:ul|pre)\\b[^>]*>|\\{@(?:code|literal)\\b|[{}]");

  /**
   * Matches the rest of a line that contains a {@code <pre>} tag, starting after the tag, if the
   * line contains the first line of multi-line preformatted text. Does not match if the rest of the
   * line contains only spaces, HTML tags, and the start of an inline Javadoc tag, or if it contains
   * {@code </pre>}.
   */
  private static final Pattern TEXT_AFTER_PRE_TAG =
      Pattern.compile("(?!.*</(?i:pre)\\b)(?:<[^>\n]*>|\\{@\\w+|\\h)*+.+\\R");

  /** How to use the Options doclet. */
  private static final String USAGE =
      String.join(
          System.lineSeparator(),
          "Provided by Options doclet:",
          "-docfile <file>        Specify file into which options documentation is inserted",
          "-outfile <file>        Specify destination for resulting output",
          "-d <directory>         Destination directory for -outfile",
          "-i                     Edit the docfile in-place",
          "-format javadoc        Format output as a Javadoc comment",
          "-classdoc              Include 'main' class documentation in output",
          "-singledash            Use single dashes for long options (see"
              + " org.plumelib.options.Options)",
          "See the OptionsDoclet documentation for more details.");

  /** Help message about options that can be specified multiple times. */
  private static final String LIST_HELP =
      "<code>[+]</code> means option can be specified multiple times";

  /** Marker for start of options documentation. */
  private String startDelim = "<!-- start options doc (DO NOT EDIT BY HAND) -->";

  /** Marker for end of options documentation. */
  private String endDelim = "<!-- end options doc -->";

  /** The file into which options documentation is inserted. */
  private @Nullable File docFile = null;

  /** File name of destination for output. */
  private @Nullable String outFileName = null;

  /** Name of destination directory. */
  private @Nullable String destDir = null;

  /** Destination for output; is set from destDir and outFileName. */
  private @Nullable File outFile = null;

  /** If true, then edit docFile in place (and docFile is non-null). */
  private boolean inPlace = false;

  /** If true, then output format is Javadoc. */
  private boolean formatJavadoc = false;

  /** If true, then include the class's main Javadoc comment. */
  private boolean includeClassDoc = false;

  /** The doclet environment. */
  private DocletEnvironment denv;

  /** The command-line options. */
  private Options options;

  /** The DocTrees instance associated with {@link #denv}. */
  private DocTrees docTrees;

  /** Used to report errors. */
  private Reporter reporter;

  /** Create an OptionsDoclet. */
  @SuppressWarnings({
    "nullness:initialization.fields.uninitialized", // init() sets reporter, run() sets denv
    "initializedfields:contracts.postcondition" // init() sets reporter, run() sets denv
  })
  public OptionsDoclet() {}

  // //////////////////////////////////////////////////////////////////////
  // Doclet-specific methods
  //

  @Override
  public void init(Locale locale, Reporter reporter) {
    this.reporter = reporter;
  }

  @Override
  public String getName() {
    return getClass().getSimpleName();
  }

  @Override
  public Set<? extends Doclet.Option> getSupportedOptions() {
    return docletOptions;
  }

  @Override
  public SourceVersion getSupportedSourceVersion() {
    return SourceVersion.latest();
  }

  @Override
  @SuppressWarnings("PMD.AvoidAccessibilityAlteration")
  public boolean run(DocletEnvironment denv) {
    this.denv = denv;
    postprocessOptions();
    docTrees = denv.getDocTrees();

    List<Object> objs = new ArrayList<>();
    for (Element doc : denv.getSpecifiedElements()) {
      if (!isTypeElement(doc)) {
        throw new Error(
            String.format("Unexpected specified element of kind %s: %s", doc.getKind(), doc));
      }

      Class<?> clazz;
      try {
        @BinaryName String className = getBinaryName((TypeElement) doc);
        @SuppressWarnings("PMD.UseProperClassLoader") // context class loader lacks needed classes
        ClassLoader loader = OptionsDoclet.class.getClassLoader();
        clazz = Class.forName(className, true, loader);
      } catch (ClassNotFoundException e) {
        e.printStackTrace();
        for (URI uri : new ClassGraph().getClasspathURIs()) {
          System.out.println(uri);
        }
        return false;
      }

      // It would be possible for OptionsDoclet to do all its processing without instantiating any
      // classes, by parsing source files.  However, it is simpler to re-use the existing Options
      // class, which requires instantiation, rather than re-implementing functionality.
      if (needsInstantiation(clazz)) {
        try {
          Constructor<?> c = clazz.getDeclaredConstructor();
          c.setAccessible(true);
          @SuppressWarnings("signedness:assignment")
          @Signed Object signedObj = c.newInstance(new Object[0]);
          objs.add(signedObj);
        } catch (Exception e) {
          System.out.println("Classpath:");
          for (URI uri : new ClassGraph().getClasspathURIs()) {
            System.out.println("  " + uri);
          }
          e.printStackTrace();
          return false;
        }
      } else {
        objs.add(clazz);
      }
    }

    if (objs.isEmpty()) {
      System.out.println("Error: no classes found");
      return false;
    }

    Object[] objarray = objs.toArray();
    options = new Options(objarray);
    if (options.getOptions().isEmpty()) {
      System.out.println("Error: no @Option-annotated fields found");
      return false;
    }

    processJavadoc();
    try {
      write();
    } catch (Throwable e) {
      e.printStackTrace();
      return false;
    }

    return OK;
  }

  // //////////////////////////////////////////////////////////////////////
  // Javadoc command-line options
  //

  // The doclet cannot use the Options class itself because Javadoc specifies its own way of
  // handling command-line arguments.

  /** A value that indicates that a method completed successfully. */
  private static final boolean OK = true;

  /**
   * A command-line option to the Javadoc doclet; implements the {@link Doclet.Option} interface.
   *
   * <p>Is abstract because it does not provide an implementation of the {@code process} method.
   */
  /*package*/ @SuppressWarnings("PMD.DataClass") // Doclet.Option requires the getters
  abstract static class DocletOption implements Doclet.Option {
    /** The number of arguments this option will consume. */
    private final int argumentCount;

    /** The user-friendly description of the option. */
    private final String description;

    /**
     * The list of names and aliases that may be used to identify the option. Each starts with "-"
     * or "--".
     */
    private final List<String> names;

    /**
     * A user-friendly string description of the option's parameters, or the empty string if this
     * option has no parameters.
     */
    private final String parameters;

    /**
     * Creates a new DocletOption.
     *
     * @param name the option's name, starting with "-" or "--"
     * @param parameters a user-friendly string description of the option's parameters, or the empty
     *     string if this option has no parameters
     * @param argumentCount the number of arguments this option will consume
     * @param description the user-friendly description of the option
     */
    /*package*/ DocletOption(
        String name, String parameters, int argumentCount, String description) {
      this.argumentCount = argumentCount;
      this.description = description;
      this.names = List.of(name);
      this.parameters = parameters;
    }

    /**
     * Creates a new DocletOption with an aliased name.
     *
     * @param name the option's name, starting with "-" or "--"
     * @param alias the option's alias, starting with "-" or "--"
     * @param parameters a user-friendly string description of the option's parameters, or the empty
     *     string if this option has no parameters
     * @param argumentCount the number of arguments this option will consume
     * @param description the user-friendly description of the option
     */
    /*package*/ DocletOption(
        String name, String alias, String parameters, int argumentCount, String description) {
      this.argumentCount = argumentCount;
      this.description = description;
      this.names = List.of(name, alias);
      this.parameters = parameters;
    }

    @Override
    public int getArgumentCount() {
      return argumentCount;
    }

    @Override
    public String getDescription() {
      return description;
    }

    @Override
    public Doclet.Option.Kind getKind() {
      return Doclet.Option.Kind.STANDARD;
    }

    @Override
    public List<String> getNames() {
      return names;
    }

    @Override
    public String getParameters() {
      return parameters;
    }
  }

  /** The command-line options for OptionsDoclet. */
  @SuppressWarnings(
      "nullness:method.invocation" // when methods such as printError() are called, the receiver
  // (an OptionsDoclet) is initialized
  )
  private final Set<DocletOption> docletOptions =
      Set.of(
          new DocletOption(
              "--docfile",
              "-docfile",
              "file",
              1,
              "the output is the contents of this file, with some text replaced") {
            @Override
            public boolean process(String option, List<String> arguments) {
              assert arguments.size() == 1;
              String docFileName = arguments.get(0);
              docFile = new File(docFileName);
              if (!docFile.exists()) {
                printError("-docfile file not found: " + docFile);
                return false;
              }
              if (docFile != null && outFile != null && outFile.equals(docFile)) {
                printError("docfile must be different from outfile");
                return false;
              }
              return OK;
            }
          },
          new DocletOption("--outfile", "-outfile", "file", 1, "the destination for the output") {
            @Override
            public boolean process(String option, List<String> arguments) {
              assert arguments.size() == 1;
              outFileName = arguments.get(0);
              // TODO: move to later and centralize.
              if (docFile != null && outFileName != null && new File(outFileName).equals(docFile)) {
                printError("docfile must be different from outfile");
                return false;
              }
              return OK;
            }
          },
          new DocletOption("-d", "directory", 1, "the destination directory for the output file") {
            @Override
            public boolean process(String option, List<String> arguments) {
              assert arguments.size() == 1;
              destDir = arguments.get(0);
              return OK;
            }
          },
          new DocletOption("-i", "", 0, "the docfile should be edited in place") {
            @Override
            public boolean process(String option, List<String> arguments) {
              assert arguments.isEmpty();
              inPlace = true;
              return OK;
            }
          },
          new DocletOption(
              "--format", "-format", "formatname", 1, "the output format: javadoc or html") {
            @Override
            public boolean process(String option, List<String> arguments) {
              assert arguments.size() == 1;
              String format = arguments.get(0);
              if (!format.equals("javadoc") && !format.equals("html")) {
                printError("unrecognized output format: " + format);
                return false;
              }
              setFormatJavadoc(format.equals("javadoc"));
              return OK;
            }
          },
          new DocletOption("--classdoc", "-classdoc", "", 0, "include 'main' class documentation") {
            @Override
            public boolean process(String option, List<String> arguments) {
              assert arguments.isEmpty();
              includeClassDoc = true;
              return OK;
            }
          },
          new DocletOption(
              "--singledash",
              "-singledash",
              "",
              0,
              "show long options with leading \"-\" instead of \"--\"") {
            @Override
            public boolean process(String option, List<String> arguments) {
              assert arguments.isEmpty();
              setUseSingleDash(true);
              return OK;
            }
          });

  /**
   * Sets variables that can only be set after all command-line options have been processed. Issues
   * errors and halts if any command-line options are incompatible with one another.
   */
  private void postprocessOptions() {
    if (outFileName != null) {
      if (destDir != null) {
        this.outFile = new File(destDir, outFileName);
      } else {
        this.outFile = new File(outFileName);
      }
    }

    boolean hasError = false;
    if (inPlace && outFile != null) {
      printError("-i and -outfile cannot be used at the same time");
      hasError = true;
    }
    if (inPlace && docFile == null) {
      printError("-i supplied but --docfile was not");
      hasError = true;
    }
    if (docFile != null && outFile != null && outFile.equals(docFile)) {
      printError("--docfile must be different from --outfile");
      hasError = true;
    }
    if (hasError) {
      System.err.println(USAGE);
      System.exit(1);
    }
  }

  /**
   * Determine if a class needs to be instantiated in order to work properly with {@link Options}.
   *
   * @param clazz the class whose values will be created by command-line arguments
   * @return true if the class needs to be instantiated before command-line arguments are parsed
   */
  private static boolean needsInstantiation(Class<?> clazz) {
    for (Field f : clazz.getDeclaredFields()) {
      if (f.isAnnotationPresent(org.plumelib.options.Option.class)
          && !Modifier.isStatic(f.getModifiers())) {
        return true;
      }
    }
    return false;
  }

  /**
   * Print error message via delegation to {@link #reporter}.
   *
   * @param msg message to print
   */
  private void printError(String msg) {
    reporter.print(Diagnostic.Kind.ERROR, msg);
  }

  // //////////////////////////////////////////////////////////////////////
  // File IO methods
  //

  /** Write the output of this doclet to the correct file. */
  public void write() {
    String output = output();

    File file;
    if (outFile != null) {
      file = outFile;
    } else if (inPlace) {
      assert docFile != null
          : "@AssumeAssertion(nullness): dependent: docFile is non-null if inPlace is true";
      file = docFile;
    } else {
      System.out.println(output);
      return;
    }

    try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(file.toPath(), UTF_8))) {
      out.println(output);
    } catch (IOException e) {
      throw new UncheckedIOException("Problem writing to " + file, e);
    }
  }

  /**
   * Returns the final output of this doclet. The string returned by this method is the output seen
   * by the user.
   *
   * @return the user-visible doclet output
   */
  public String output() {
    if (docFile == null) {
      if (formatJavadoc) {
        return optionsToJavadoc(0, 99);
      } else {
        return optionsToHtml(0);
      }
    }

    return newDocFileText();
  }

  /**
   * Returns the result of inserting the options documentation into the docfile.
   *
   * @return the docfile, but with the command-line argument documentation updated
   */
  @RequiresNonNull("docFile")
  @SuppressWarnings("PMD.AssignmentInOperand") // idiomatic read-until-null loop
  private String newDocFileText() {
    StringJoiner b = new StringJoiner(LINE_SEPARATOR);
    try (BufferedReader doc = Files.newBufferedReader(docFile.toPath(), UTF_8)) {
      String docline;
      boolean replacing = false;
      boolean replacedOnce = false;

      while ((docline = doc.readLine()) != null) {
        String trimmedLine = docline.trim();
        if (replacing) {
          if (trimmedLine.equals(endDelim)) {
            replacing = false;
          } else {
            continue;
          }
        }

        b.add(docline);

        if (!replacedOnce && trimmedLine.equals(startDelim)) {
          if (formatJavadoc) {
            int starIndex = docline.indexOf('*');
            b.add(docline.substring(0, starIndex + 1));
            String jdoc = optionsToJavadoc(starIndex, 100);
            b.add(jdoc);
            if (jdoc.endsWith("</ul>")) {
              b.add(docline.substring(0, starIndex + 1));
            }
          } else {
            b.add(optionsToHtml(0));
          }
          replacedOnce = true;
          replacing = true;
        }
      }
      if (!replacedOnce) {
        System.err.println("Did not find start delimiter: " + startDelim);
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return b.toString();
  }

  // //////////////////////////////////////////////////////////////////////
  // HTML and Javadoc processing methods
  //

  /**
   * Returns the enclosed elements of the given type that have the given kind.
   *
   * @param type a type
   * @param kind the kind of elements to return
   * @return the enclosed elements of the given type that have the given kind
   */
  private List<VariableElement> enclosedElementsOfKind(TypeElement type, ElementKind kind) {
    List<VariableElement> result = new ArrayList<>();
    for (Element ee : type.getEnclosedElements()) {
      if (ee.getKind() == kind) {
        result.add((VariableElement) ee);
      }
    }
    return result;
  }

  /**
   * Returns the fields defined by the given type.
   *
   * @param type a type
   * @return the fields defined by the given type
   */
  private List<VariableElement> fields(TypeElement type) {
    return enclosedElementsOfKind(type, ElementKind.FIELD);
  }

  /**
   * Returns the enum constants defined by the given type.
   *
   * @param type a type
   * @return the enum constants defined by the given type
   */
  private List<VariableElement> enumConstants(TypeElement type) {
    return enclosedElementsOfKind(type, ElementKind.ENUM_CONSTANT);
  }

  /** Adds Javadoc info to each option in {@code options.getOptions()}. */
  public void processJavadoc() {
    for (Options.OptionInfo oi : options.getOptions()) {
      @SuppressWarnings("signature") // non-array non-primitive => Class.getName(): @BinaryName
      @FullyQualifiedName String className = Signatures.binaryNameToFullyQualified(oi.getDeclaringClass().getName());
      TypeElement optDoc = denv.getElementUtils().getTypeElement(className);
      if (optDoc != null) {
        String nameWithUnderscores = oi.longName.replace('-', '_');
        for (VariableElement fd : fields(optDoc)) {
          if (nameWithUnderscores.equals(
              Options.fieldNameToOptionName(fd.getSimpleName().toString()))) {
            DocCommentTree fieldComment = docTrees.getDocCommentTree(fd);
            String jdoc;
            if (fieldComment == null) {
              jdoc = "";
            } else if (formatJavadoc) {
              jdoc = docCommentToJavadoc(fieldComment);
            } else {
              jdoc = elementToHtml(fd, false);
            }
            // If the field has no main description (it has no Javadoc comment, or its Javadoc
            // comment has only block tags), then use the @Option description.  It is a string
            // rather than a Javadoc (HTML) comment, so escape it.
            oi.jdoc = jdoc.isBlank() ? StringEscapeUtils.escapeHtml4(oi.description) : jdoc;
            break;
          }
        }
      }
      if (oi.baseType.isEnum()) {
        processEnumJavadoc(oi);
      }
    }
  }

  /**
   * Initializes {@link Options.OptionInfo#enumJdoc} for the given {@code OptionInfo}: creates a
   * mapping from the name of each enum constant to the main description of its Javadoc, or to the
   * empty string if the constant has no Javadoc.
   *
   * @param oi the enum option whose Javadoc to read
   */
  @SuppressWarnings("ModifyCollectionInEnhancedForLoop")
  private void processEnumJavadoc(Options.OptionInfo oi) {
    Enum<?>[] constants = (Enum<?>[]) oi.baseType.getEnumConstants();
    if (constants == null) {
      return;
    }

    oi.enumJdoc = new LinkedHashMap<>();

    for (Enum<?> constant : constants) {
      assert oi.enumJdoc != null : "@AssumeAssertion(nullness): bug in flow?";
      oi.enumJdoc.put(constant.name(), "");
    }

    @SuppressWarnings("signature") // non-array non-primitive => Class.getName(): @BinaryName
    @FullyQualifiedName String className = Signatures.binaryNameToFullyQualified(oi.baseType.getName());
    TypeElement enumDoc = denv.getElementUtils().getTypeElement(className);
    if (enumDoc == null) {
      return;
    }

    assert oi.enumJdoc != null : "@AssumeAssertion(nullness): bug in flow?";
    for (String name : oi.enumJdoc.keySet()) {
      for (VariableElement fd : enumConstants(enumDoc)) {
        if (fd.getSimpleName().toString().equals(name)) {
          // Use elementToHtml even if formatJavadoc is true.  The output is a list item in the
          // comment of a different class.  There, a block tag would end the main description, and
          // a relative reference such as "#RED" would refer to the wrong class.
          oi.enumJdoc.put(name, elementToHtml(fd, true));
          break;
        }
      }
    }
  }

  /**
   * Returns the HTML documentation for the underlying Options instance.
   *
   * @param refillWidth the number of columns to fit the text into, by breaking lines; if it is not
   *     positive, this method does not refill the text
   * @return the HTML documentation for the underlying Options instance
   */
  public String optionsToHtml(int refillWidth) {
    StringJoiner b = new StringJoiner(LINE_SEPARATOR);

    Set<? extends Element> classes = denv.getSpecifiedElements();
    if (includeClassDoc && !classes.isEmpty()) {
      Element firstElement = classes.iterator().next();
      b.add(elementToHtml(firstElement, false));
      b.add("<p>Command-line options:</p>");
    }

    b.add("<ul>");
    if (!options.hasGroups()) {
      b.add(optionListToHtml(options.getOptions(), 6, 2, refillWidth));
    } else {
      for (Options.OptionGroupInfo gi : options.getOptionGroups()) {
        // Do not include groups without publicized options in output
        if (!gi.anyPublicized()) {
          continue;
        }

        String ogroupHeader =
            "  <li id=\"optiongroup:"
                + gi.name.replace(" ", "-").replace("/", "-")
                + "\">"
                + gi.name;
        if (refillWidth <= 0) {
          b.add(ogroupHeader);
        } else {
          b.add(refill(escapeCommentTerminators(ogroupHeader), 6, 2, refillWidth));
        }
        b.add("      <ul>");
        b.add(optionListToHtml(gi.optionList, 12, 8, refillWidth));
        b.add("      </ul>");
        // b.add("  </li>");
      }
    }
    b.add("</ul>");

    for (Options.OptionInfo oi : options.getOptions()) {
      if (oi.list != null && !oi.unpublicized) {
        b.add("");
        b.add(LIST_HELP);
        break;
      }
    }

    return b.toString();
  }

  /**
   * Returns the HTML documentation for the underlying Options instance, formatted as a Javadoc
   * comment. In the output, an HTML entity replaces the slash of each comment terminator, so that
   * the output does not end the Javadoc comment that contains it.
   *
   * @param padding the number of leading spaces to add in the Javadoc output, before "* "
   * @param refillWidth the number of columns to fit the text into, by breaking lines
   * @return the HTML documentation for the underlying Options instance
   */
  public String optionsToJavadoc(int padding, int refillWidth) {
    StringJoiner b = new StringJoiner(LINE_SEPARATOR);
    String paddingStr = StringUtils.repeat(' ', padding);
    // `optionsToHtml` escapes the text that it refills.  This call escapes the rest of the text.
    String html = escapeCommentTerminators(optionsToHtml(refillWidth - padding - 2));
    for (String line : html.lines().toList()) {
      StringBuilder bb = new StringBuilder();
      bb.append(paddingStr);
      if (line.isBlank()) {
        bb.append('*');
      } else {
        bb.append("* ").append(line);
      }
      b.add(bb);
    }

    return b.toString();
  }

  /**
   * Returns {@code html}, with an HTML entity in place of the slash of each comment terminator. A
   * comment terminator can come from a string, such as an {@code @Option} description or a default
   * value.
   *
   * <p>Call this before refilling text, because it lengthens the text.
   *
   * @param html HTML text
   * @return {@code html}, without comment terminators
   */
  private static String escapeCommentTerminators(String html) {
    return html.replace("*/", "*&#47;");
  }

  /**
   * Returns the HTML describing many options, formatted as an HTML list.
   *
   * @param optList the options to document
   * @param padding the number of leading spaces to add before each line of HTML output, except the
   *     first one
   * @param firstLinePadding the number of leading spaces to add before the first line of HTML
   *     output
   * @param refillWidth the number of columns to fit the text into, by breaking lines
   * @return the options documented in HTML format
   */
  private String optionListToHtml(
      List<Options.OptionInfo> optList, int padding, int firstLinePadding, int refillWidth) {
    StringJoiner b = new StringJoiner(LINE_SEPARATOR);
    String paddingStr = StringUtils.repeat(" ", padding);
    for (Options.OptionInfo oi : optList) {
      if (oi.unpublicized) {
        continue;
      }
      StringBuilder bb = new StringBuilder(32);
      String optHtml = optionToHtml(oi, padding);
      bb.append(paddingStr);
      bb.append("<li id=\"option:").append(oi.longName).append("\">").append(optHtml);
      // .append("</li>");
      if (refillWidth <= 0) {
        b.add(bb);
      } else {
        String escaped = escapeCommentTerminators(bb.toString());
        b.add(refill(escaped, padding, firstLinePadding, refillWidth));
      }
    }
    return b.toString();
  }

  /**
   * Returns {@code in}, with its text refilled so that each line is at most {@code refillWidth}
   * characters long. Does not refill a {@code <ul>} list or a {@code <pre>} block; only indents
   * each of its lines by {@code padding}. Starts a new line before and after each such block. Also
   * starts a new line after a {@code <pre>} tag that is followed by the first line of multi-line
   * text, so that each line of the text has the same padding. A browser ignores that line break.
   * Ignores a tag that is within an inline {@code {@code}} or {@code {@literal}} Javadoc tag.
   *
   * @param in the string to refill
   * @param padding each line, other than the first, starts with this many spaces
   * @param firstLinePadding the first line starts with this many spaces
   * @param refillWidth the maximum width of each refilled line in the output, including the
   *     padding; if it is not positive, this method returns {@code in}
   * @return {@code in}, refilled
   */
  @SuppressWarnings("index:argument") // each index is 0 or comes from a match within `in`
  /*package*/ static String refill(String in, int padding, int firstLinePadding, int refillWidth) {
    if (refillWidth <= 0) {
      return in;
    }

    StringJoiner result = new StringJoiner(LINE_SEPARATOR);
    // The index in `in` of the start of the current text or block, which is not yet in `result`.
    int start = 0;
    int textPadding = firstLinePadding;
    // The number of <ul> and <pre> elements that contain the current token.  It is 0 within text.
    int blockDepth = 0;
    // The number of unclosed curly braces, starting from that of an inline @code or @literal tag.
    // It is 0 outside such a tag.
    int literalDepth = 0;
    Matcher matcher = BLOCK_TOKEN.matcher(in);
    while (matcher.find()) {
      String token = matcher.group();
      if (literalDepth > 0) {
        if (token.startsWith("{")) {
          literalDepth++;
        } else if (token.equals("}")) {
          literalDepth--;
        }
      } else if (token.startsWith("{@")) {
        literalDepth = 1;
      } else if (token.startsWith("</")) {
        if (blockDepth > 0) {
          blockDepth--;
          if (blockDepth == 0) {
            indentLines(in.substring(start, matcher.end()), padding, result);
            start = matcher.end();
            textPadding = padding;
          }
        }
      } else if (token.startsWith("<")) {
        if (blockDepth > 0) {
          blockDepth++;
        } else {
          int lineStart = Math.max(start, in.lastIndexOf('\n', matcher.start()) + 1);
          // If the start tag is the first text on its line, retain its indentation.
          int blockStart =
              in.substring(lineStart, matcher.start()).isBlank() ? lineStart : matcher.start();
          refillText(in.substring(start, blockStart), padding, textPadding, refillWidth, result);
          start = blockStart;
          blockDepth = 1;
        }
        if (token.regionMatches(true, 0, "<pre", 0, 4)
            && TEXT_AFTER_PRE_TAG.matcher(in).region(matcher.end(), in.length()).lookingAt()) {
          indentLines(in.substring(start, matcher.end()), padding, result);
          start = matcher.end();
        }
      }
    }
    String rest = in.substring(start);
    if (blockDepth > 0) {
      // The block has no end tag.
      indentLines(rest, padding, result);
    } else {
      refillText(rest, padding, textPadding, refillWidth, result);
    }
    return result.toString();
  }

  /**
   * Adds each line of {@code block} to {@code result}, indented by {@code padding}. If {@code
   * block} starts with "@", possibly after spaces, replaces that character by an HTML entity.
   *
   * @param block the text to indent
   * @param padding the number of spaces to add at the beginning of each line
   * @param result the lines of output, to which this method adds
   */
  private static void indentLines(String block, int padding, StringJoiner result) {
    String paddingStr = StringUtils.repeat(" ", padding);
    escapeInitialAtSign(block).lines().forEach(line -> result.add(paddingStr + line));
  }

  /**
   * Returns {@code text}, but with an HTML entity in place of an at sign that starts {@code text},
   * possibly after spaces. Javadoc treats an at sign at the start of a line as a block tag.
   *
   * @param text text that will start a line of a Javadoc comment
   * @return {@code text}, with an initial at sign escaped
   */
  private static String escapeInitialAtSign(String text) {
    return text.replaceFirst("^(\\h*)@", "$1&#64;");
  }

  /**
   * Refills {@code text} so that each line is at most {@code refillWidth} characters long, and adds
   * each resulting line to {@code result}. Does not break a line before a word that starts with
   * "@". If {@code text} itself starts with "@", replaces that character by an HTML entity. Does
   * nothing if {@code text} is blank.
   *
   * @param text the text to refill
   * @param padding each line, other than the first, starts with this many spaces
   * @param firstLinePadding the first line starts with this many spaces
   * @param refillWidth the maximum width of each line, including the padding; a line that contains
   *     a longer word can exceed it
   * @param result the lines of output, to which this method adds
   */
  private static void refillText(
      String text, int padding, int firstLinePadding, int refillWidth, StringJoiner result) {
    if (text.isBlank()) {
      return;
    }

    String compressedSpaces = text.strip().replaceAll("[ \t\n\r]+", " ");
    // Accommodate google-java-format bug: https://github.com/google/google-java-format/issues/84 .
    // In general, prefer {@code ...} to <code>...</code>.
    compressedSpaces = compressedSpaces.replaceAll("<code> ", "<code>");
    // The text after a block starts a new line, even if it was on the same line as the end tag of
    // the block.
    compressedSpaces = escapeInitialAtSign(compressedSpaces);
    String paddingStr = StringUtils.repeat(" ", padding);
    StringBuilder line = new StringBuilder(StringUtils.repeat(" ", firstLinePadding));
    // The text to put before the next word.  It is empty if `line` contains no words.
    String separator = "";
    // Do not split before "@", because Javadoc treats "@" at the start of a line as a block tag.
    for (String word : compressedSpaces.split(" (?!@)", -1)) {
      if (!separator.isEmpty() && line.length() + 1 + word.length() > refillWidth) {
        result.add(line);
        line.setLength(0);
        line.append(paddingStr);
        separator = "";
      }
      line.append(separator).append(word);
      separator = " ";
    }
    result.add(line);
  }

  /**
   * Returns the line of HTML describing one Option.
   *
   * @param oi the option to describe
   * @param padding the number of spaces to add at the beginning of the detail line (after the line
   *     with the option itself)
   * @return HTML describing oi
   */
  public String optionToHtml(Options.OptionInfo oi, int padding) {
    StringBuilder b = new StringBuilder(64);
    try (Formatter f = new Formatter(b)) {
      if (oi.shortName != null) {
        f.format("<b>-%s</b> ", oi.shortName);
      }
      for (String a : oi.aliases) {
        f.format("<b>%s</b> ", a);
      }
      String prefix = getUseSingleDash() ? "-" : "--";
      f.format("<b>%s%s=</b><i>%s</i>", prefix, oi.longName, oi.typeName);
      if (oi.list != null) {
        b.append(" <code>[+]</code>");
      }
      f.format(".%n ");
      f.format("%s", StringUtils.repeat(" ", padding));

      String jdoc = ((oi.jdoc == null) ? "" : oi.jdoc);
      if (oi.noDocDefault || oi.defaultStr == null) {
        f.format("%s", jdoc);
      } else {
        String defaultStr = "default: " + oi.defaultStr;
        // The default string must be HTML-escaped since it comes from a string
        // rather than a Javadoc comment.
        String suffix = "";
        if (jdoc.endsWith("</p>")) {
          suffix = "</p>";
          jdoc = jdoc.substring(0, jdoc.length() - suffix.length());
        }
        f.format("%s [%s]%s", jdoc, StringEscapeUtils.escapeHtml4(defaultStr), suffix);
      }
    }
    if (oi.baseType.isEnum()) {
      b.append(LINE_SEPARATOR).append("<ul>").append(LINE_SEPARATOR);
      assert oi.enumJdoc != null
          : "@AssumeAssertion(nullness): dependent: non-null if oi.baseType is an enum";
      for (Map.Entry<String, String> entry : oi.enumJdoc.entrySet()) {
        b.append("  <li><b>").append(entry.getKey()).append("</b>");
        if (entry.getValue().length() != 0) {
          b.append(' ').append(entry.getValue());
        }
        // b.append("</li>");
        b.append(LINE_SEPARATOR);
      }
      b.append("</ul>").append(LINE_SEPARATOR);
    }
    return b.toString();
  }

  /**
   * Returns the main description of a Javadoc comment, with each inline @link tag replaced by HTML.
   * The output omits each block tag.
   *
   * <p>Currently, the output is non-hyperlinked HTML. This keeps most of the information in the
   * comment while still being presentable. Ideally, each @link tag would be converted to an HTML
   * link that points to actual documentation.
   *
   * <p>The output omits the indentation that is common to every line after the first.
   *
   * @param docCommentTree a Javadoc comment to convert to HTML
   * @return HTML version of doc
   */
  public static String docCommentToHtml(@Nullable DocCommentTree docCommentTree) {
    if (docCommentTree == null) {
      return "";
    }
    return docCommentToHtml(docCommentTree, new DocCommentToHtmlVisitor(false));
  }

  /**
   * Returns the main description of {@code docCommentTree}, converted to HTML by {@code visitor}.
   *
   * @param docCommentTree a Javadoc comment to convert to HTML
   * @param visitor a newly-created visitor, which does the conversion
   * @return HTML version of {@code docCommentTree}
   */
  private static String docCommentToHtml(
      DocCommentTree docCommentTree, DocCommentToHtmlVisitor visitor) {
    StringBuilder result = new StringBuilder();
    visitor.visitDocComment(docCommentTree, result);
    return stripCommonIndentation(result.toString());
  }

  /**
   * Returns the main description of the Javadoc comment of {@code element}, converted to HTML. This
   * method is like {@link #docCommentToHtml(DocCommentTree)}, but it replaces each {@code @value}
   * tag by the value of the constant, and it can also remove same-page links.
   *
   * @param element a program element
   * @param removeSamePageLinks if true, replace each HTML link to an anchor on the same page, such
   *     as {@code <a href="#RED">red</a>}, by the content of the link; but retain a link to an
   *     anchor that this doclet creates
   * @return HTML version of the Javadoc comment of {@code element}, or the empty string if {@code
   *     element} has no Javadoc comment
   */
  private String elementToHtml(Element element, boolean removeSamePageLinks) {
    DocCommentTree docComment = docTrees.getDocCommentTree(element);
    if (docComment == null) {
      return "";
    }
    TreePath elementPath = docTrees.getPath(element);
    return docCommentToHtml(
        docComment,
        new DocCommentToHtmlVisitor(
            removeSamePageLinks, valueTag -> constantValue(valueTag, docComment, elementPath)));
  }

  /**
   * Returns the value of the constant to which {@code valueTag} refers, as a Java expression such
   * as {@code 5} or {@code "hello"}.
   *
   * @param valueTag a {@code @value} tag
   * @param docComment the Javadoc comment that contains {@code valueTag}
   * @param elementPath the path to the program element that {@code docComment} documents, or null
   *     if its source code is not available
   * @return the value of the constant to which {@code valueTag} refers, or null if {@code valueTag}
   *     has no reference, contains a format string, or does not refer to a constant
   */
  private @Nullable String constantValue(
      ValueTree valueTag, DocCommentTree docComment, @Nullable TreePath elementPath) {
    ReferenceTree reference = valueTag.getReference();
    if (reference == null || valueTag.getFormat() != null || elementPath == null) {
      return null;
    }
    DocTreePath referencePath = DocTreePath.getPath(elementPath, docComment, reference);
    if (referencePath == null) {
      return null;
    }
    if (!(docTrees.getElement(referencePath) instanceof VariableElement variable)) {
      return null;
    }
    Object value = variable.getConstantValue();
    return value == null ? null : denv.getElementUtils().getConstantExpression(value);
  }

  /**
   * Returns the main description of {@code docCommentTree}, including its inline tags.
   *
   * <p>The output omits each block tag, because the output becomes part of the main description of
   * another Javadoc comment. A block tag there would end that main description.
   *
   * <p>The output omits the indentation that is common to every line after the first.
   *
   * @param docCommentTree a Javadoc comment
   * @return the main description of {@code docCommentTree}, without the comment delimiters and the
   *     asterisks
   */
  /*package*/ static String docCommentToJavadoc(DocCommentTree docCommentTree) {
    StringBuilder result = new StringBuilder();
    for (DocTree dt : docCommentTree.getFullBody()) {
      result.append(dt);
    }
    return stripCommonIndentation(result.toString());
  }

  /**
   * Returns {@code text}, without the indentation that is common to every line after the first.
   * Also removes trailing spaces from each line after the first.
   *
   * <p>This makes the output of this doclet independent of the JDK version, except in the case
   * described below. In a {@code DocCommentTree}, each line after the first retains the space that
   * follows the asterisk, under JDK 24 and earlier. JDK 25 and later usually remove that space, but
   * not if the comment's text starts on the same line as the opening delimiter.
   *
   * <p>If the first line ends within a {@code <pre>} element, then indentation relative to the
   * first line is significant, so this method removes at most one space from the start of each
   * line: the space that follows the asterisk. If the JDK already removed that space, and every
   * line after the first is indented relative to the first line, then this method removes one space
   * too many. It cannot avoid doing so, because {@code text} does not indicate what the JDK
   * removed. Under JDK 24 and earlier, if the comment indents its text by more than one space, then
   * the extra spaces remain on each line after the first.
   *
   * @param text all or part of the text of a Javadoc comment, without the comment delimiters and
   *     the asterisks
   * @return {@code text}, without common indentation
   */
  private static String stripCommonIndentation(String text) {
    int newlinePos = text.indexOf('\n');
    if (newlinePos == -1) {
      return text;
    }
    // The first line is separate because a DocCommentTree never retains its indentation.
    String firstLine = text.substring(0, newlinePos + 1);
    String rest = text.substring(newlinePos + 1);
    if (!endsWithinPre(firstLine)) {
      return firstLine + rest.stripIndent();
    }

    boolean allIndented = rest.lines().allMatch(line -> line.isBlank() || line.startsWith(" "));
    StringJoiner result = new StringJoiner("\n");
    // The limit of -1 retains trailing empty strings, and thus a trailing newline.
    for (String line : rest.split("\n", -1)) {
      String unindented = allIndented && line.startsWith(" ") ? line.substring(1) : line;
      result.add(unindented.stripTrailing());
    }
    return firstLine + result;
  }

  /**
   * Returns true if {@code html} ends within a {@code <pre>} element.
   *
   * @param html the beginning of some HTML text
   * @return true if {@code html} contains a {@code <pre>} tag that it does not close
   */
  private static boolean endsWithinPre(String html) {
    String lowerCase = html.toLowerCase(Locale.ROOT);
    int prePos = Math.max(lowerCase.lastIndexOf("<pre>"), lowerCase.lastIndexOf("<pre "));
    return prePos > lowerCase.lastIndexOf("</pre>");
  }

  /**
   * Returns HTML that displays {@code text} literally. The result is also suitable for use in a
   * Javadoc comment: it contains no at-sign, which Javadoc might treat as starting a tag.
   *
   * @param text plain text, not HTML
   * @return HTML that displays {@code text}
   */
  private static String textToHtml(String text) {
    return StringEscapeUtils.escapeHtml4(text).replace("@", "&#64;");
  }

  /**
   * Returns HTML that displays {@code text} literally, in code font. Like the result of {@link
   * #textToHtml}, the result is also suitable for use in a Javadoc comment.
   *
   * @param text plain text, not HTML
   * @return HTML that displays {@code text} in code font
   */
  private static String textToCodeHtml(String text) {
    return "<code>" + textToHtml(text) + "</code>";
  }

  /** Converts a DocTree to an HTML string. */
  /*package*/ static class DocCommentToHtmlVisitor
      extends SimpleDocTreeVisitor<Void, StringBuilder> {

    /**
     * If true, replace each HTML link to an anchor on the same page, such as {@code <a
     * href="#RED">red</a>}, by the content of the link; but retain a link to an anchor that this
     * doclet creates.
     */
    private final boolean removeSamePageLinks;

    /**
     * Returns the value of the constant to which a {@code @value} tag refers, or null if the value
     * is not known.
     */
    private final Function<ValueTree, @Nullable String> constantValue;

    /** True while visiting the content of a link whose start tag this visitor omitted. */
    private boolean inRemovedLink = false;

    /**
     * Creates a new DocCommentToHtmlVisitor that does not know the value of any constant.
     *
     * @param removeSamePageLinks if true, replace each HTML link to an anchor on the same page by
     *     the content of the link; but retain a link to an anchor that this doclet creates
     */
    public DocCommentToHtmlVisitor(boolean removeSamePageLinks) {
      this(removeSamePageLinks, valueTag -> null);
    }

    /**
     * Creates a new DocCommentToHtmlVisitor.
     *
     * @param removeSamePageLinks if true, replace each HTML link to an anchor on the same page by
     *     the content of the link; but retain a link to an anchor that this doclet creates
     * @param constantValue returns the value of the constant to which a {@code @value} tag refers,
     *     or null if the value is not known
     */
    public DocCommentToHtmlVisitor(
        boolean removeSamePageLinks, Function<ValueTree, @Nullable String> constantValue) {
      super();
      this.removeSamePageLinks = removeSamePageLinks;
      this.constantValue = constantValue;
    }

    @Override
    protected Void defaultAction(DocTree node, StringBuilder sb) {
      // The default action does not recurse.  It needs to be overridden for any DocTree whose
      // elements should be investigated (which is most of them!).
      String text = node.toString();
      // The text of a Markdown comment is a RawTextTree rather than a TextTree.  This compares the
      // kind's name because RawTextTree and DocTree.Kind.MARKDOWN do not exist before JDK 23.
      sb.append(node.getKind().name().equals("MARKDOWN") ? escapeAtSigns(text) : text);
      return null;
    }

    /**
     * Visit each element of a list in turn.
     *
     * @param list a list of DocTrees
     * @param sb where to produce output
     */
    /*package*/ void visitList(List<? extends DocTree> list, StringBuilder sb) {
      for (DocTree dt : list) {
        visit(dt, sb);
      }
    }

    // public Void visit(DocTree node, StringBuilder sb)

    // public Void visitAttribute(AttributeTree node, StringBuilder sb)
    // public Void visitAuthor(AuthorTree node, StringBuilder sb)
    // public Void visitComment(CommentTree node, StringBuilder sb)
    // public Void visitDeprecated(DeprecatedTree node, StringBuilder sb)

    @Override
    public Void visitDocComment(DocCommentTree node, StringBuilder sb) {
      visitList(node.getFullBody(), sb);
      return null;
    }

    // public Void visitDocRoot(DocRootTree node, StringBuilder sb)
    // public Void visitDocType(DocTypeTree node, StringBuilder sb)

    @Override
    public Void visitEndElement(EndElementTree node, StringBuilder sb) {
      if (inRemovedLink && node.getName().toString().equalsIgnoreCase("a")) {
        inRemovedLink = false;
        return null;
      }
      return defaultAction(node, sb);
    }

    // public Void visitEntity(EntityTree node, StringBuilder sb)
    // public Void visitErroneous(ErroneousTree node, StringBuilder sb)
    // public Void visitHidden(HiddenTree node, StringBuilder sb)
    // public Void visitIdentifier(IdentifierTree node, StringBuilder sb)
    // public Void visitIndex(IndexTree node, StringBuilder sb)
    // public Void visitInheritDoc(InheritDocTree node, StringBuilder sb)

    @Override
    public Void visitLink(LinkTree node, StringBuilder sb) {
      List<? extends DocTree> label = node.getLabel();
      if (!label.isEmpty()) {
        visitList(label, sb);
      } else {
        sb.append(textToCodeHtml(node.getReference().getSignature()));
      }
      return null;
    }

    // LiteralTree is for {@code ...} and {@literal ...}.
    @Override
    public Void visitLiteral(LiteralTree node, StringBuilder sb) {
      // Do not call visitText, because Javadoc does not interpret entities within {@code ...}.
      sb.append(textToCodeHtml(node.getBody().getBody()));
      return null;
    }

    // public Void visitOther(DocTree node, StringBuilder sb)
    // public Void visitParam(ParamTree node, StringBuilder sb)
    // public Void visitProvides(ProvidesTree node, StringBuilder sb)
    // public Void visitReference(ReferenceTree node, StringBuilder sb)
    // public Void visitReturn(ReturnTree node, StringBuilder sb)

    @Override
    public Void visitSee(SeeTree node, StringBuilder sb) {
      List<? extends DocTree> references = node.getReference();
      // This loop can't use `StringJoiner` because `visit(references.get(i), sb)` works by side
      // effect.
      for (int i = 0; i < references.size(); i++) {
        if (i > 0) {
          sb.append(", ");
        }
        sb.append("<code>");
        visit(references.get(i), sb);
        sb.append("</code>");
      }
      return null;
    }

    // public Void visitSerial(SerialTree node, StringBuilder sb)
    // public Void visitSerialData(SerialDataTree node, StringBuilder sb)
    // public Void visitSerialField(SerialFieldTree node, StringBuilder sb)
    // public Void visitSince(SinceTree node, StringBuilder sb)

    @Override
    public Void visitStartElement(StartElementTree node, StringBuilder sb) {
      if (removeSamePageLinks && isRemovableLink(node)) {
        inRemovedLink = true;
        return null;
      }
      if (node.getName().toString().equalsIgnoreCase("a")) {
        // HTML does not permit nested links, so the omitted link has no end tag.
        inRemovedLink = false;
      }
      return defaultAction(node, sb);
    }

    /**
     * Returns true if {@code node} starts a link to an anchor on the same page, such as {@code <a
     * href="#RED">}, other than an anchor that this doclet creates. This doclet creates an anchor
     * for each option, such as {@code #option:verbose}, and for each option group, such as {@code
     * #optiongroup:Debugging}.
     *
     * @param node the start tag of an HTML element
     * @return true if {@code node} starts a link to an anchor on the same page, other than an
     *     anchor that this doclet creates
     */
    private static boolean isRemovableLink(StartElementTree node) {
      if (!node.getName().toString().equalsIgnoreCase("a")) {
        return false;
      }
      for (DocTree dt : node.getAttributes()) {
        if (dt instanceof AttributeTree attribute
            && attribute.getName().toString().equalsIgnoreCase("href")) {
          List<? extends DocTree> value = attribute.getValue();
          if (value == null) {
            return false;
          }
          // The value contains multiple DocTrees if it contains an HTML entity.
          StringBuilder href = new StringBuilder();
          for (DocTree valuePart : value) {
            href.append(valuePart);
          }
          // `unescapeHtml4()` does not handle "&num;", which is new in HTML 5.
          // Like a browser, `trim()` ignores leading spaces and control characters.
          String url =
              StringEscapeUtils.unescapeHtml4(href.toString().replace("&num;", "#")).trim();
          return url.startsWith("#")
              && !url.startsWith("#option:")
              && !url.startsWith("#optiongroup:");
        }
      }
      return false;
    }

    @Override
    public Void visitSummary(SummaryTree node, StringBuilder sb) {
      visitList(node.getSummary(), sb);
      return null;
    }

    @Override
    public Void visitText(TextTree node, StringBuilder sb) {
      sb.append(escapeAtSigns(node.getBody()));
      return null;
    }

    /**
     * Returns {@code text}, but with an HTML entity in place of each at sign that starts {@code
     * text} or a line of it. The text might be the label of a link that starts a line. If the
     * output is put in a Javadoc comment, then Javadoc would parse an unescaped at sign there as
     * the start of a block tag.
     *
     * @param text text from a Javadoc comment
     * @return {@code text}, with at signs that start a line escaped
     */
    private static String escapeAtSigns(String text) {
      return text.replaceAll("(?m)^([ \\t]*)@", "$1&#64;");
    }

    // public Void visitThrows(ThrowsTree node, StringBuilder sb)
    // public Void visitUnknownBlockTag(UnknownBlockTagTree node, StringBuilder sb)
    // public Void visitUnknownInlineTag(UnknownInlineTagTree node, StringBuilder sb)
    // public Void visitUses(UsesTree node, StringBuilder sb)

    // Do not output the tag, because its reference might be relative to a class other than the one
    // whose documentation contains the output.
    @Override
    public Void visitValue(ValueTree node, StringBuilder sb) {
      ReferenceTree reference = node.getReference();
      if (reference == null) {
        return defaultAction(node, sb);
      }
      String value = constantValue.apply(node);
      sb.append(value == null ? textToCodeHtml(reference.getSignature()) : textToHtml(value));
      return null;
    }

    // public Void visitVersion(VersionTree node, StringBuilder sb)

  }

  // //////////////////////////////////////////////////////////////////////
  // Signature string methods
  //

  /**
   * Returns true if the given element kind is a type, i.e., a class, enum, interface, or annotation
   * type.
   *
   * @param element the element to test
   * @return true, iff the given kind is a type kind
   */
  public static boolean isTypeElement(Element element) {
    ElementKind elementKind = element.getKind();
    return elementKind.isClass() || elementKind.isInterface();
  }

  // This method is copied from the Checker Framework's ElementUtils class.

  /**
   * Returns the binary name of the given type.
   *
   * @param te a type
   * @return the binary name of the type
   */
  @SuppressWarnings("signature:return") // string manipulation
  public static @BinaryName String getBinaryName(TypeElement te) {
    Element enclosing = te.getEnclosingElement();
    String simpleName = te.getSimpleName().toString();
    if (enclosing == null) { // is this possible?
      return simpleName;
    }
    if (isTypeElement(enclosing)) {
      return getBinaryName((TypeElement) enclosing) + "$" + simpleName;
    } else if (enclosing.getKind() == ElementKind.PACKAGE) {
      PackageElement pe = (PackageElement) enclosing;
      if (pe.isUnnamed()) {
        return simpleName;
      } else {
        return pe.getQualifiedName() + "." + simpleName;
      }
    } else {
      // This case occurs for anonymous inner classes. Fall back to the flatname method.
      // return ((ClassSymbol) te).flatName().toString();
      throw new Error();
    }
  }

  // //////////////////////////////////////////////////////////////////////
  // Getters and Setters
  //

  /**
   * Returns true if the output format is Javadoc, false if the output format is HTML.
   *
   * @return true if the output format is Javadoc, false if the output format is HTML
   */
  public boolean getFormatJavadoc() {
    return formatJavadoc;
  }

  /**
   * Supply true to set the output format to Javadoc, false to set the output format to HTML.
   *
   * @param val true to set the output format to Javadoc, false to set the output format to HTML
   */
  public void setFormatJavadoc(boolean val) {
    if (val && !formatJavadoc) {
      startDelim = "* " + startDelim;
      endDelim = "* " + endDelim;
    } else if (!val && formatJavadoc) {
      startDelim = Strings.CS.removeStart(startDelim, "* ");
      endDelim = Strings.CS.removeStart(endDelim, "* ");
    }
    this.formatJavadoc = val;
  }

  /**
   * Returns true if using a single dash (as opposed to a double dash) for command-line options.
   *
   * @return true if using a single dash (as opposed to a double dash) for command-line options
   */
  public boolean getUseSingleDash() {
    return options.getUseSingleDash();
  }

  /**
   * See {@link Options#setUseSingleDash(boolean)}.
   *
   * @param val if true, use a single dash (as opposed to a double dash) for command-line options
   */
  public void setUseSingleDash(boolean val) {
    options.setUseSingleDash(val);
  }
}
