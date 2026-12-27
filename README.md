# sqlcj for IntelliJ IDEA

[sqlcj](https://github.com/sqlcj/sqlcj) generates type-safe Java code from your
PostgreSQL queries. This plugin shows the errors sqlcj finds in your query and
schema files while you type, before you save:

```sql
-- name: FindUserByEmail :optional
SELECT *
FROM users
WHERE emial = :email;
```

Here `emial` is underlined, because `users` has no such column.

New to sqlcj? The [quickstart](https://sqlcj.org/docs/latest/quickstart/) sets up
a first project.

## Between a query and its method

- **From SQL to Java:** use **Go to Declaration or Usages** (Ctrl+B) on the name
  `FindUserByEmail` in the line `-- name:`. It opens the generated repository at
  the method `findUserByEmail`.
- **From Java to SQL:** click **Go to SQL Query** above the method in the
  generated repository. It opens the query file with the name `FindUserByEmail`
  selected.

Generate the code with sqlcj first, and again after you rename a query. The
plugin does not generate it.

Your own Java code reaches the SQL through the generated method: go to the
method's declaration, and click the link there.

## Requirements

- IntelliJ IDEA 2026.1.4 or later. No subscription is needed.
- A project with a `sqlcj.yaml` or `sqlcj.yml`, in the directory of the SQL files
  or in one above.
- A trusted project. The plugin starts nothing in
  [Safe Mode](https://www.jetbrains.com/help/idea/project-security.html).
- A project on this machine, not one in WSL, in a container, or on another
  machine.

You need no Java for the plugin. It uses the one IntelliJ IDEA runs on.

## Settings

Both settings are in **Settings | Tools | sqlcj**, and both can stay empty:

| Setting | Value |
| --- | --- |
| JDK | The home directory of a JDK 17 or later to use instead of the runtime of IntelliJ IDEA |
| Server JAR | A sqlcj language server to use instead of the one in the plugin |

They belong to IntelliJ IDEA and not to a project, because they decide which
program runs. The project's own JDK, `JAVA_HOME`, and `PATH` are not used. A
change restarts the server.

## When something is missing

- **Nothing is underlined.** Open a SQL file and look at **Language Services** in
  the status bar. A server that has stopped is shown there with an error. Open
  its error output or restart it there. **Help | Show Log** leads to `idea.log`,
  which has the server's errors too, and says when the JDK in the settings has no
  Java.
- **Nothing is underlined in a new Maven or Gradle project.** The plugin starts
  when IntelliJ IDEA has imported the build. A SQL file outside every module of
  the project does not start it.
- **Nothing is underlined after you trusted the project.** Close the project
  and open it again.
- **There is no link above the method.** The directory of the generated code must
  be a source directory of the project: reload the Maven or Gradle project after
  the first generation. The link is also hidden while **Code vision** or its
  entry **LSP Code Lens** is off in **Settings | Editor | Inlay Hints**.
- **"Unable to resolve table"** comes from the Database plugin of IntelliJ IDEA
  and not from sqlcj. That plugin only knows the tables of its data sources, and
  says so while there is none.

## License

[Apache License 2.0](LICENSE). [NOTICE](NOTICE) names the software in the
plugin.
