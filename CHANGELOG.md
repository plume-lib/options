# Plume-lib Options change log

## 9.9.9 (2026-08-??)

- Tested under Java 27.
- Requires Java 21 to run.
- Incompatible change: `tokenize` removes the quote characters that delimit
  quoted text, as a shell does.  Previously, the returned tokens contained them.
  A client that removes quote characters from the tokens itself should stop
  doing so; otherwise, it corrupts values that begin or end with a quote
  character.
- With `-format javadoc`, `OptionsDoclet` wraps the text that follows a `<ul>`
  list, and it retains the line breaks of a `<pre>` block.
- The output of `OptionsDoclet` does not depend on the JDK version.  Previously,
  under JDK 24 and earlier, most lines of a description started with an extra
  space.
- With `-format javadoc`, the output of `OptionsDoclet` omits each block tag,
  such as `@see` or `@since`, in the Javadoc of an option.  `-format html`
  already omitted block tags.
- If the Javadoc of an option contains only block tags, `OptionsDoclet` outputs
  the description in the `@Option` annotation, as it already did for an option
  without Javadoc.
- With `-format javadoc`, `OptionsDoclet` outputs `*&#47;` in place of `*/`, which
  would end the enclosing Javadoc comment.

## 3.0.0 (2026-08-05)

- Requires Java 17 to run.

## 2.0.3 (2022-12-07)

- Tested under JDK 19.
- Permit variable names to use either camelCase or snake_case.
  This has no effect on how the user supplies command-line arguments.

## 2.0.2 (2022-10-18)

- Tested under JDK 18.
- Don't use version of Apache Commons Text that has a security vulnerability.

## 2.0.1 (2022-07-15)

- Tested under JDK 17.

## 2.0.0 (2021-07-11)

- Options version 2.x supports Java 11 and higher.
  Options version 1.x supports Java 8 and Java 11.
- OptionsDoclet supports "--" or "-" prefix for long options to OptionsDoclet.
  For instance, you can pass it `-singledash` as before or the new `--singledash`.
  This is independent of the `setUseSingleDash()` method of Options itself.
  This is also independent of the `-singledash` and `--singledash` options to OptionsDoclet.

## 1.0.5 (2021-01-01)

- Add colon after "default" in option descriptions
- Documentation improvements

## 1.0.4 (2020-01-25)

- Documentation and annotation improvements

## 1.0.3 (2019-10-30)

- Bug fixes

## 1.0.2 (2019-07-03)

- Minor improvements

## 1.0.0

- Require Java 8

## 0.3.3

- Support `Path` as an option variable type

## 0.3.2

- Make getOptionsString public
- Build file improvements, such as work around bug in shadowJar task

## 0.3.1

- Document the need to set `docletpath`
- Prefer camelCase to underscore-separated method and field names.
- Introduce `tokenize` method, reduce number of `parse*` methods
