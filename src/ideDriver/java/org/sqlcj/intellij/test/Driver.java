package org.sqlcj.intellij.test;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ApplicationStarter;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Runs one scenario inside the IDE. The arguments are its name, the project's
 * directory, and the file that gets "passed" or the failure.
 */
public final class Driver implements ApplicationStarter {

    @Override
    public int getRequiredModality() {
        return NOT_IN_EDT;
    }

    @Override
    public void main(List<String> args) {
        Path project = Path.of(args.get(2));
        String result;

        try {
            run(args.get(1), project);
            result = "passed";
        } catch (Throwable e) {
            StringWriter trace = new StringWriter();

            e.printStackTrace(new PrintWriter(trace));
            result = trace.toString();
        }

        try {
            Files.writeString(Path.of(args.get(3)), result);
        } catch (Exception e) {
            e.printStackTrace();
        }

        ApplicationManager.getApplication().exit(true, true, false);
    }

    private static void run(String scenario, Path project) throws Exception {
        switch (scenario) {
            case "project", "plainText" -> Scenarios.outcomes(project, scenario.equals("plainText"));
            case "untrusted" -> Scenarios.untrusted(project);
            case "laterConfiguration" -> Scenarios.laterConfiguration(project);
            case "laterModule" -> Scenarios.laterModule(project);
            case "brokenServer" -> Scenarios.brokenServer(project);
            default -> throw new IllegalArgumentException(scenario);
        }
    }
}
