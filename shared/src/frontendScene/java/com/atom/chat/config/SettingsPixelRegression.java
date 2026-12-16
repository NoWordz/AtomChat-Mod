package com.atom.chat.config;

import com.atom.lib.frontend.checker.ScenarioCheck;
import com.atom.lib.frontend.checker.SceneCaptureIO;
import com.atom.lib.frontend.checker.SceneProcessCheck;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;

/** Runs the existing timed settings replay and compares it to the checked-in captures. */
public final class SettingsPixelRegression {
    public static void main(String[] args) throws Exception {
        byte[] design = Files.readAllBytes(Path.of(args[0]));
        var reference = SceneCaptureIO.read(Path.of(args[1]));
        Path agent = Path.of(args[2]);
        Path capture = Path.of(args[3]).toAbsolutePath();
        var baselines = reference.samples().stream().map(sample -> new ScenarioCheck.Baseline(sample, 0,
                sample.observations().keySet().stream().collect(Collectors.toMap(key -> key, key -> 0.0)))).toList();

        Files.createDirectories(capture.getParent());
        Path launcher = capture.resolveSibling("scene-launcher.args");
        Files.write(launcher, List.of("-Djava.awt.headless=true", "-javaagent:" + agent + "=interaction",
                "-cp", System.getProperty("java.class.path"), SettingsContractScene.class.getName())
                .stream().map(SettingsPixelRegression::quote).toList());
        Path java = Path.of(System.getProperty("java.home"), "bin", "java.exe");
        var differences = SceneProcessCheck.run(List.of(java.toString(), "@" + launcher), capture, design,
                baselines, Duration.ofSeconds(90));
        if (!differences.isEmpty()) {
            Path log = capture.resolveSibling(capture.getFileName() + ".process.log");
            if (Files.isRegularFile(log)) Files.copy(log, System.err);
            throw new AssertionError(String.join(System.lineSeparator(), differences));
        }
        System.out.println("Settings pixel regression passed: " + baselines.size() + " scenes (zero tolerance)");
    }

    private static String quote(String value) {
        return '"' + value.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
    }
}
