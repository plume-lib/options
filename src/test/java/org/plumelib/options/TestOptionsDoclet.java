package org.plumelib.options;

import com.sun.source.doctree.DocCommentTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.util.DocTrees;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePath;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledForJreRange;
import org.junit.jupiter.api.condition.JRE;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Tests the OptionsDoclet class. */
public class TestOptionsDoclet {

  /** Creates a new TestOptionsDoclet. */
  public TestOptionsDoclet() {}

  /**
   * Returns the result of parsing {@code comment}.
   *
   * @param comment a Javadoc comment, including its delimiters
   * @return the parse tree for {@code comment}
   * @throws IOException if the compiler cannot read its input
   */
  private static DocCommentTree parse(String comment) throws IOException {
    String source = comment + "\nclass C {}\n";
    JavaFileObject file =
        new SimpleJavaFileObject(URI.create("string:///C.java"), JavaFileObject.Kind.SOURCE) {
          @Override
          public CharSequence getCharContent(boolean ignoreEncodingErrors) {
            return source;
          }
        };
    JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
    JavacTask task = (JavacTask) compiler.getTask(null, null, null, null, null, List.of(file));
    CompilationUnitTree unit = task.parse().iterator().next();
    TreePath classPath = new TreePath(new TreePath(unit), unit.getTypeDecls().get(0));
    return DocTrees.instance(task).getDocCommentTree(classPath);
  }

  /**
   * Returns the result of applying {@link OptionsDoclet#docCommentToHtml} to {@code comment}.
   *
   * @param comment a Javadoc comment, including its delimiters
   * @return the HTML for {@code comment}
   * @throws IOException if the compiler cannot read its input
   */
  private static String toHtml(String comment) throws IOException {
    return OptionsDoclet.docCommentToHtml(parse(comment));
  }

  /**
   * Returns the result of applying {@link OptionsDoclet#docCommentToJavadoc} to {@code comment}.
   *
   * @param comment a Javadoc comment, including its delimiters
   * @return the Javadoc text for {@code comment}
   * @throws IOException if the compiler cannot read its input
   */
  private static String toJavadoc(String comment) throws IOException {
    return OptionsDoclet.docCommentToJavadoc(parse(comment));
  }

  /**
   * Returns the result of running {@link OptionsDoclet} on {@code clazz}.
   *
   * @param clazz a top-level class in the same package as this class
   * @param format the output format: "javadoc" or "html"
   * @param dir an existing directory, in which this method creates a file
   * @param extraOptions additional command-line options for the doclet, such as "-classdoc"
   * @return the output of the doclet
   * @throws IOException if there is trouble reading or writing a file
   */
  private static String runDoclet(Class<?> clazz, String format, Path dir, String... extraOptions)
      throws IOException {
    Path outFile = dir.resolve("options." + format);
    List<String> args =
        new ArrayList<>(
            List.of(
                "-quiet",
                "-doclet",
                OptionsDoclet.class.getName(),
                "-docletpath",
                System.getProperty("java.class.path"),
                "-classpath",
                System.getProperty("java.class.path"),
                "-format",
                format,
                "-outfile",
                outFile.toString()));
    args.addAll(List.of(extraOptions));
    args.add("src/test/java/org/plumelib/options/" + clazz.getSimpleName() + ".java");
    int exitStatus =
        ToolProvider.getSystemDocumentationTool()
            .run(null, null, null, args.toArray(new String[0]));
    Assertions.assertEquals(0, exitStatus);
    return Files.readString(outFile);
  }

  /**
   * Tests that, with {@code -format javadoc}, the output contains the Javadoc of each enum
   * constant, without block tags, Javadoc links, or links to an anchor on the same page. A block
   * tag would end the main description of the comment that contains the output, and that comment
   * might not be in the scope of a link's reference.
   *
   * @param tempDir a temporary directory
   * @throws IOException if there is trouble reading or writing a file
   */
  @Test
  public void testJavadocEnumConstants(@TempDir Path tempDir) throws IOException {
    Assertions.assertEquals(
        List.of(
            "* <ul>",
            "*   <li id=\"option:color\"><b>--color=</b><i>enum</i>. The color of the output. [default: RED]",
            "*       <ul>",
            "*         <li><b>RED</b> The color of a tomato that is not unripe.",
            "*         <li><b>GREEN</b> The color of grass.",
            "*",
            "*       <p>Also the color of leaves, but not of a <em>ripe</em> tomato.",
            "*",
            "*       <p>See <a href=\"https://example.com/\">an example</a>.",
            "*         <li><b>BLUE</b>",
            "*       </ul>",
            "* </ul>"),
        runDoclet(ClassWithDocumentedEnum.class, "javadoc", tempDir).lines().toList());
  }

  /** Tests that the HTML omits the space that follows the asterisk on each line of a comment. */
  @Test
  public void testCommonIndentation() throws IOException {
    Assertions.assertEquals(
        "First line\nsecond line.\n\n<p>A <b>bold</b>\n<code>code</code> word.",
        toHtml(
            """
            /**
             * First line
             * second line.
             *
             * <p>A <b>bold</b>
             * {@code code} word.
             */\
            """));
  }

  /** Tests a comment whose text starts on the same line as the opening delimiter. */
  @Test
  public void testTextOnOpeningLine() throws IOException {
    Assertions.assertEquals(
        "First line\nsecond line.",
        toHtml(
            """
            /** First line
             * second line. */\
            """));
  }

  /** Tests that the Javadoc text omits common indentation and block tags. */
  @Test
  public void testJavadocBlockTags() throws IOException {
    Assertions.assertEquals(
        "First line\n<ul>\n  <li>{@code item}\n</ul>",
        toJavadoc(
            """
            /**
             * First line
             * <ul>
             *   <li>{@code item}
             * </ul>
             *
             * @see String
             * @since 1.0,
             *     or earlier
             */\
            """));
    Assertions.assertEquals("", toJavadoc("/** @see String */"));
  }

  /**
   * Tests that the description in {@code @Option} documents an option whose Javadoc comment has
   * only a block tag.
   */
  @ParameterizedTest
  @ValueSource(strings = {"javadoc", "html"})
  public void testBlockTagOnly(String format, @TempDir Path dir) throws IOException {
    String output = runDoclet(BlockTagOnlyOption.class, format, dir);
    Assertions.assertTrue(output.contains("Set the timeout (&gt; 0) [default: 5]"), () -> output);
  }

  /**
   * Tests that the Javadoc output does not contain a comment terminator, even if the description in
   * {@code @Option} and the default value do.
   */
  @Test
  public void testCommentTerminator(@TempDir Path dir) throws IOException {
    String output = runDoclet(BlockTagOnlyOption.class, "javadoc", dir);
    Assertions.assertFalse(output.contains("*/"), () -> output);
    // Escaping a comment terminator lengthens it, but does not make a line too long.
    Assertions.assertTrue(output.lines().allMatch(line -> line.length() <= 99), () -> output);
    Assertions.assertTrue(output.contains("src/**&#47;*.java [default: "), () -> output);
    Assertions.assertTrue(output.contains("test/**&#47;*.java]"), () -> output);
  }

  /** Tests that {@code refill} wraps the text after a list, but does not change the list. */
  @Test
  public void testRefillAfterList() {
    Assertions.assertEquals(
        List.of(
            "  <li>An option whose description is",
            "    long enough to wrap.",
            "    <ul>",
            "      <li>outer item that is too long to fit",
            "        <ul>",
            "          <li>inner item",
            "        </ul>",
            "    </ul>",
            "    This text follows the list, and it",
            "    is long enough to wrap. [default: A]",
            "    <ul>",
            "      <li><b>A</b>",
            "    </ul>"),
        OptionsDoclet.refill(
                """
                <li>An option whose description is long enough to wrap.
                <ul>
                  <li>outer item that is too long to fit
                    <ul>
                      <li>inner item
                    </ul>
                </ul>

                This text follows the list, and it is long
                enough to wrap. [default: A]
                <ul>
                  <li><b>A</b>
                </ul>
                """,
                4,
                2,
                40)
            .lines()
            .toList());
  }

  /** Tests that {@code refill} does not change preformatted text that follows a list. */
  @Test
  public void testRefillPreformattedText() {
    Assertions.assertEquals(
        List.of(
            "  <li>Text.",
            "    <ul>",
            "      <li>item",
            "    </ul>",
            "    <pre>",
            "      outer",
            "        inner",
            "    </pre>",
            "    More text."),
        OptionsDoclet.refill(
                """
                <li>Text.
                <ul>
                  <li>item
                </ul>
                <pre>
                  outer
                    inner
                </pre>
                More
                text.
                """,
                4,
                2,
                40)
            .lines()
            .toList());
  }

  /** Tests that {@code refill} recognizes a block whose start tag has attributes or is indented. */
  @Test
  public void testRefillBlockStartTag() {
    Assertions.assertEquals(
        List.of(
            "  <li>Text.",
            "    <pre class=\"language-java\">",
            "      outer",
            "        inner",
            "    </pre>",
            "    More text.",
            "      <pre>",
            "        outer",
            "          inner",
            "      </pre>"),
        OptionsDoclet.refill(
                """
                <li>Text.
                <pre class="language-java">
                  outer
                    inner
                </pre>
                More
                text.
                  <pre>
                    outer
                      inner
                  </pre>
                """,
                4,
                2,
                40)
            .lines()
            .toList());
  }

  /** Tests that {@code refill} wraps text that is on the same line as the end tag of a block. */
  @Test
  public void testRefillAfterEndTag() {
    Assertions.assertEquals(
        List.of(
            "  <li>Text.",
            "    <ul>",
            "      <li>item",
            "    </ul>",
            "    [default: a value that is long",
            "    enough to wrap]",
            "    <ul>",
            "      <li>item",
            "    </ul>",
            "    <pre>",
            "      outer",
            "        inner",
            "    </pre>",
            "    More text."),
        OptionsDoclet.refill(
                """
                <li>Text.
                <ul>
                  <li>item
                </ul> [default: a value that is long enough to wrap]
                <ul>
                  <li>item
                </ul><pre>
                  outer
                    inner
                </pre> More
                text.
                """,
                4,
                2,
                40)
            .lines()
            .toList());
  }

  /** Tests that {@code refill} ignores a tag that is within an inline literal. */
  @Test
  public void testRefillTagInLiteral() {
    Assertions.assertEquals(
        List.of(
            "  <li>Text.",
            "    <pre>{@code",
            "    if (b) {",
            "      end = \"</ul></pre>\";",
            "    }",
            "    start = \"<ul>\";",
            "    }</pre>",
            "    Text {@literal <ul> </ul>} more text."),
        OptionsDoclet.refill(
                """
                <li>Text.
                <pre>{@code
                if (b) {
                  end = "</ul></pre>";
                }
                start = "<ul>";
                }</pre>
                Text {@literal
                <ul>
                </ul>} more
                text.
                """,
                4,
                2,
                60)
            .lines()
            .toList());
  }

  /** Tests that {@code refill} recognizes a block whose start tag follows text on the same line. */
  @Test
  public void testRefillBlockAfterText() {
    Assertions.assertEquals(
        List.of(
            "  <li>Text. Example:",
            "    <pre>",
            "      outer",
            "        inner",
            "    </pre>",
            "    <p>",
            "    <pre>",
            "    code",
            "    </pre>",
            "    Values:",
            "    <ul>",
            "      <li>item",
            "    </ul>"),
        OptionsDoclet.refill(
                """
                <li>Text.
                Example: <pre>
                  outer
                    inner
                </pre>
                <p><pre>
                code
                </pre>
                Values: <ul>
                  <li>item
                </ul>
                """,
                4,
                2,
                40)
            .lines()
            .toList());
  }

  /**
   * Tests that {@code refill} retains the alignment of preformatted text that starts on the same
   * line as the {@code <pre>} tag.
   */
  @Test
  public void testRefillTextAfterPreTag() {
    Assertions.assertEquals(
        List.of(
            "  <li>Text.",
            "    <pre>",
            "    outer",
            "      inner",
            "    outer2</pre>",
            "    <PRE class=\"language-java\">",
            "    {@code outer",
            "      inner}</PRE>",
            "    <ul>",
            "      <li><pre>",
            "    outer",
            "      inner</pre>",
            "    </ul>",
            "    <pre>one line</pre>",
            "    <pre><code>",
            "    outer",
            "    </code></pre>"),
        OptionsDoclet.refill(
                """
                <li>Text.
                <pre>outer
                  inner
                outer2</pre>
                <PRE class="language-java">{@code outer
                  inner}</PRE>
                <ul>
                  <li><pre>outer
                  inner</pre>
                </ul>
                <pre>one line</pre>
                <pre><code>
                outer
                </code></pre>
                """,
                4,
                2,
                40)
            .lines()
            .toList());
  }

  /** Tests that {@code refill} recognizes a block whose tags are uppercase. */
  @Test
  public void testRefillUppercaseTag() {
    Assertions.assertEquals(
        List.of(
            "  <li>Text.",
            "    <UL>",
            "      <LI>item",
            "    </UL>",
            "    <PRE>",
            "      outer",
            "        inner",
            "    </PRE>",
            "    More text."),
        OptionsDoclet.refill(
                """
                <li>Text.
                <UL>
                  <LI>item
                </UL>
                <PRE>
                  outer
                    inner
                </PRE>
                More
                text.
                """,
                4,
                2,
                40)
            .lines()
            .toList());
  }

  /** Tests that {@code refill} wraps the text that follows a word that is too long for a line. */
  @Test
  public void testRefillLongWord() {
    Assertions.assertEquals(
        List.of(
            "  <li>See",
            "    https://example.com/a/very/long/path/name",
            "    for more information about this",
            "    option.",
            "    <ul>",
            "      <li>item",
            "    </ul>",
            "    https://example.com/a/very/long/path/name",
            "    https://example.com/another/long/path"),
        OptionsDoclet.refill(
                """
                <li>See https://example.com/a/very/long/path/name
                for more information about this option.
                <ul>
                  <li>item
                </ul>
                https://example.com/a/very/long/path/name
                https://example.com/another/long/path
                """,
                4,
                2,
                40)
            .lines()
            .toList());
  }

  /** Tests that {@code refill} does not start a line with a word that starts with an at sign. */
  @Test
  public void testRefillAtSign() {
    Assertions.assertEquals(
        List.of(
            "  <li>Text.",
            "    <ul>",
            "      <li>item",
            "    </ul>",
            "    Issue a warning about each",
            "    redundant @Nullable annotation.",
            "    <ul>",
            "      <li>item",
            "    </ul>",
            "    The annotation is written as",
            "    {@code @NonNull}."),
        OptionsDoclet.refill(
                """
                <li>Text.
                <ul>
                  <li>item
                </ul>
                Issue a warning about each redundant @Nullable annotation.
                <ul>
                  <li>item
                </ul>
                The annotation is written as {@code @NonNull}.
                """,
                4,
                2,
                40)
            .lines()
            .toList());
  }

  /** Tests that {@code refill} escapes an at sign that starts the text after a block. */
  @Test
  public void testRefillAtSignAfterBlock() {
    Assertions.assertEquals(
        List.of(
            "  <li>Text.",
            "    <ul>",
            "      <li>item",
            "    </ul>",
            "    &#64;Nullable values are allowed,",
            "    but not @NonNull ones.",
            "    <pre>",
            "    code",
            "    </pre>",
            "    &#64;Nullable values are allowed."),
        OptionsDoclet.refill(
                """
                <li>Text.
                <ul>
                  <li>item
                </ul> @Nullable values are allowed, but not @NonNull ones.
                <pre>
                code
                </pre> @Nullable values are allowed.
                """,
                4,
                2,
                40)
            .lines()
            .toList());
  }

  /** Tests that {@code refill} escapes an at sign that directly follows a {@code <pre>} tag. */
  @Test
  public void testRefillAtSignAfterPreTag() {
    Assertions.assertEquals(
        List.of(
            "  <li>Text.",
            "    <pre>",
            "    &#64;Override",
            "    void m() {}</pre>",
            "    <ul>",
            "      <li><pre>",
            "     &#64;Override",
            "    void m() {}</pre>",
            "    </ul>"),
        OptionsDoclet.refill(
                """
                <li>Text.
                <pre>@Override
                void m() {}</pre>
                <ul>
                  <li><pre> @Override
                void m() {}</pre>
                </ul>
                """,
                4,
                2,
                40)
            .lines()
            .toList());
  }

  /** Tests that {@code refill} does not break a line before an at sign that follows a tab. */
  @Test
  public void testRefillAtSignAfterTab() {
    Assertions.assertEquals(
        List.of("  Text that nearly fills the", "    line @NonNull more text."),
        OptionsDoclet.refill("Text that nearly fills the line \t@NonNull more text.", 4, 2, 36)
            .lines()
            .toList());
  }

  /** Tests that the HTML retains indentation that is relative to other lines of the comment. */
  @Test
  public void testRelativeIndentation() throws IOException {
    Assertions.assertEquals(
        "Example:\n<pre>\n  outer\n    inner\n</pre>",
        toHtml(
            """
            /**
             * Example:
             * <pre>
             *   outer
             *     inner
             * </pre>
             */\
            """));
  }

  /** Tests that the HTML contains the converted content of a {@code @summary} tag. */
  @Test
  public void testSummaryTag() throws IOException {
    Assertions.assertEquals(
        "The opposite of <code>#GREEN</code>. More text.",
        toHtml("/** {@summary The opposite of {@link #GREEN}.} More text. */"));
  }

  /** Tests that the HTML contains the reference of a {@code @value} tag, but not the tag. */
  @Test
  public void testValueTag() throws IOException {
    Assertions.assertEquals(
        "At most <code>#LIMIT</code> entries.", toHtml("/** At most {@value #LIMIT} entries. */"));
  }

  /**
   * Tests that the output contains the value of the constant to which a {@code @value} tag refers,
   * or the reference if the field is not a constant.
   *
   * @param format the output format: "javadoc" or "html"
   * @param dir a temporary directory
   * @throws IOException if there is trouble reading or writing a file
   */
  @ParameterizedTest
  @ValueSource(strings = {"javadoc", "html"})
  public void testValueTagOfConstant(String format, @TempDir Path dir) throws IOException {
    String output = runDoclet(ClassWithValueTag.class, format, dir, "-classdoc");
    for (String expected :
        List.of(
            "Qualified: 5.",
            "Relative: &quot;&lt;a&#64;b&gt;&quot;.",
            "Variable: <code>#variable</code>.",
            "Formatted: <code>#LIMIT</code>.",
            "</b> Enum constant: 7.")) {
      Assertions.assertTrue(output.contains(expected), () -> expected + " not in: " + output);
    }
  }

  /**
   * Tests that the HTML escapes an at sign that starts the label of a link, because Javadoc would
   * parse an at sign that starts a line as the start of a block tag. An at sign within a {@code
   * @code} tag is also escaped, because the HTML contains a {@code <code>} element instead of the
   * tag.
   */
  @Test
  public void testAtSignInLinkLabel() throws IOException {
    Assertions.assertEquals(
        "First line\n&#64;Foo is next to a@b.\n<pre><code>int i;\n&#64;Override\nvoid m()</code></pre>",
        toHtml(
            """
            /**
             * First line
             * {@linkplain #A @Foo} is next to a@b.
             * <pre>{@code int i;
             * @Override
             * void m()}</pre>
             */\
            """));
  }

  /**
   * Tests that the HTML escapes an at sign that starts the label of a link in a Markdown comment.
   * JDK 22 and earlier do not support Markdown comments.
   */
  @Test
  @EnabledForJreRange(min = JRE.JAVA_23)
  public void testAtSignInMarkdownLinkLabel() throws IOException {
    Assertions.assertEquals(
        "First line\n&#64;Foo is next to a@b.",
        toHtml(
            """
            /// First line
            /// {@linkplain #A @Foo} is next to a@b.\
            """));
  }

  /**
   * Tests that removing a same-page link that has no end tag retains the end tag of a later link.
   */
  @Test
  public void testRemoveUnclosedSamePageLink() throws IOException {
    for (String samePageLink : List.of("<a href=\"#RED\">", "<a href=\"#RED\"/>")) {
      StringBuilder html = new StringBuilder();
      new OptionsDoclet.DocCommentToHtmlVisitor(true)
          .visitDocComment(
              parse("/** " + samePageLink + "red, <a href=\"https://e.com/\">site</a>. */"), html);
      Assertions.assertEquals("red, <a href=\"https://e.com/\">site</a>.", html.toString());
    }
  }

  /**
   * Tests that a same-page link is removed even if its URL contains HTML entities or starts with
   * whitespace, and that other links are retained. A link to the documentation of an option or of
   * an option group is retained, because that documentation is in the output of the doclet.
   */
  @Test
  public void testRemoveSamePageLinkNormalizesUrl() throws IOException {
    for (String url : List.of("#RED", "&#35;RED", "&#x23;RED", "&num;RED", " #RED", "&#32;#RED")) {
      StringBuilder html = new StringBuilder();
      new OptionsDoclet.DocCommentToHtmlVisitor(true)
          .visitDocComment(parse("/** See <a href=\"" + url + "\">red</a>. */"), html);
      Assertions.assertEquals("See red.", html.toString(), url);
    }
    for (String url :
        List.of(
            "https://e.com/#RED",
            "https://e.com/&#35;RED",
            "Other.html#RED",
            "#option:color",
            "&#35;option:color",
            "#optiongroup:Colors")) {
      String text = "See <a href=\"" + url + "\">red</a>.";
      StringBuilder html = new StringBuilder();
      new OptionsDoclet.DocCommentToHtmlVisitor(true)
          .visitDocComment(parse("/** " + text + " */"), html);
      Assertions.assertEquals(text, html.toString(), url);
    }
  }

  /**
   * Tests that {@link OptionsDoclet#docCommentToHtml} retains a link to an anchor on the same page,
   * because the anchor might be in the output of the doclet.
   */
  @Test
  public void testSamePageAnchor() throws IOException {
    String text = "See <a href=\"#option:color\">the color option</a>.";
    Assertions.assertEquals(text, toHtml("/** " + text + " */"));
  }

  /** Tests that the HTML retains indentation relative to a first line that is preformatted. */
  @Test
  public void testIndentationRelativeToFirstLine() throws IOException {
    Assertions.assertEquals(
        "<pre>first\n  second</pre>",
        toHtml(
            """
            /** <pre>first
             *   second</pre> */\
            """));
    Assertions.assertEquals(
        "<pre>first\n  second\n\nthird</pre>",
        toHtml(
            """
            /** <pre>first
             *   second
             *
             * third</pre> */\
            """));
  }

  /** Tests a comment that contains only one line. */
  @Test
  public void testOneLine() throws IOException {
    Assertions.assertEquals("Only line.", toHtml("/** Only line. */"));
  }

  /** Tests that the HTML contains no inline Javadoc tag. */
  @Test
  public void testInlineTags() throws IOException {
    Assertions.assertEquals(
        "Use <code>--flag</code>, <code>String</code>, or the label.",
        toHtml("/** Use {@code --flag}, {@link String}, or {@link String the label}. */"));
  }

  /** Tests that the HTML escapes the content of an inline Javadoc tag, but not other text. */
  @Test
  public void testEscapeHtml() throws IOException {
    Assertions.assertEquals(
        "<b>Use</b> <code>List&lt;String&gt;</code>, <code>a &amp;&amp; b</code>,"
            + " <code>&amp;lt;</code>, <code>x &lt; y</code>, or &lt;.",
        toHtml(
            "/** <b>Use</b> {@code List<String>}, {@code a && b},"
                + " {@code &lt;}, {@literal x < y}, or &lt;. */"));
    Assertions.assertEquals(
        "See <code>java.util.List&lt;String&gt;</code>.",
        toHtml("/** See {@link java.util.List<String>}. */"));
  }

  /** Tests that the HTML escapes the text of inline tags. */
  @Test
  public void testInlineTagEscaping() throws IOException {
    Assertions.assertEquals(
        "<code>#use(java.util.List&lt;String&gt;)</code>",
        toHtml("/** {@link #use(java.util.List<String>)} */"));
    Assertions.assertEquals(
        "<code>List&lt;String&gt; &amp;amp;</code>", toHtml("/** {@code List<String> &amp;} */"));
    Assertions.assertEquals(
        "<code>{&#64;notARealTag value}</code>", toHtml("/** {@code {@notARealTag value}} */"));
  }
}
