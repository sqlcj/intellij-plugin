# Contributing

## Requirements

- A JDK 21.
- For the tests, about 6 GB of free memory.
- The JAR of the sqlcj language server. Build it in the
  [sqlcj](https://github.com/sqlcj/sqlcj) repository and copy it here. Git ignores
  it, and packaging fails without it.

```bash
mkdir -p server
cp ../sqlcj/sqlcj-language-server/target/sqlcj-language-server-*.jar server/sqlcj-language-server.jar
```

## Building and testing

```bash
./gradlew build
```

The first run downloads IntelliJ IDEA 2026.1.4, the oldest supported version. To
use an installed one instead, name its directory in every command:

```bash
./gradlew build -PidePath="$HOME/.local/share/JetBrains/Toolbox/apps/intellij-idea"
```

The installable plugin is `build/distributions/sqlcj-0.1.1.zip`.

The tests install it in the real IntelliJ IDEA and start that six times, on a
large machine three at once, without a window. Each start has temporary directories and an empty
environment, so your own IntelliJ IDEA is not touched. The logs of the last starts
are in `build/ide-test/logs`. They always contain errors about plugins of
IntelliJ IDEA that need a subscription.

`-PtestIdePath=<directory>` tests in another version than the one the plugin is
built with. JetBrains' verifier takes the same option:

```bash
./gradlew ideTest verifyPlugin -PtestIdePath=/opt/idea-2026.3.2
```

GitHub runs the tests on Linux, macOS, and Windows for every push to `master` and
every pull request.

The code of the tests has two parts: `src/ideTest` prepares and starts IntelliJ
IDEA, and `src/ideDriver` is a small plugin that acts and checks inside it.

## Trying it

```bash
./gradlew runIde
```

It copies the sample project to `build/trial`, generates its code, and opens it in
an IntelliJ IDEA with directories of its own. That one knows nothing of yours, so it
first asks for JetBrains' user agreement.

Trust the project, open `db/users.sql`, and misspell `email` in the last line.
Then press Ctrl+B on `FindUserByEmail`, and click **Go to SQL Query** above the
method that opens.
