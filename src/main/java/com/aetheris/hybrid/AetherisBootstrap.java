package com.aetheris.hybrid;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Punto de entrada ejecutable del servidor hibrido Aetheris (java -jar Aetheris-26.3-1.0.0.jar nogui).
 * Instala Forge 26.3-66.1.9 automaticamente si no existe, coloca el puente en mods/ y arranca el servidor.
 */
public final class AetherisBootstrap {

    private static final String FORGE_VERSION = "26.3-66.1.9";
    private static final String INSTALLER_URL =
            "https://maven.minecraftforge.net/net/minecraftforge/forge/" + FORGE_VERSION + "/forge-" + FORGE_VERSION + "-installer.jar";

    public static void main(String[] args) throws Exception {
        System.out.println("====================================================");
        System.out.println("   Aetheris Hybrid Server 1.0.0 (Minecraft 26.3)    ");
        System.out.println("   Forge 26.3-66.1.9 + Paper/Bukkit 26.3 Bridge     ");
        System.out.println("====================================================");

        Path workDir = Path.of(".").toAbsolutePath().normalize();
        Path modsDir = workDir.resolve("mods");
        Path pluginsDir = workDir.resolve("plugins");
        Files.createDirectories(modsDir);
        Files.createDirectories(pluginsDir);

        // 1. Instalar el puente Aetheris dentro de mods/ si es diferente o no existe
        Path selfJar = Path.of(AetherisBootstrap.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        if (Files.isRegularFile(selfJar)) {
            Path bridgeMod = modsDir.resolve("aetheris-bridge-26.3.jar");
            if (!Files.exists(bridgeMod) || Files.size(bridgeMod) != Files.size(selfJar)) {
                Files.copy(selfJar, bridgeMod, StandardCopyOption.REPLACE_EXISTING);
                System.out.println("[Aetheris] Puente hibrido instalado en: " + bridgeMod);
            }
        }

        // 2. Verificar si Forge 26.3-66.1.9 ya esta instalado; si no, descargarlo e instalarlo
        boolean isWindows = System.getProperty("os.name", "").toLowerCase().contains("win");
        Path argsFile = workDir.resolve("libraries/net/minecraftforge/forge/" + FORGE_VERSION + "/"
                + (isWindows ? "win_args.txt" : "unix_args.txt"));

        String javaExe = Path.of(System.getProperty("java.home"), "bin", isWindows ? "java.exe" : "java").toString();

        if (!Files.exists(argsFile)) {
            System.out.println("[Aetheris] Descargando Forge " + FORGE_VERSION + " (primera ejecucion)...");
            Path installer = workDir.resolve("forge-" + FORGE_VERSION + "-installer.jar");
            downloadInstaller(installer);

            System.out.println("[Aetheris] Instalando librerias del servidor Forge " + FORGE_VERSION + "...");
            Process installProc = new ProcessBuilder(javaExe, "-jar", installer.toString(), "--installServer")
                    .directory(workDir.toFile())
                    .inheritIO()
                    .start();
            int code = installProc.waitFor();
            Files.deleteIfExists(installer);
            if (code != 0 || !Files.exists(argsFile)) {
                System.err.println("[Aetheris] Error instalando Forge " + FORGE_VERSION + " (codigo " + code + ").");
                System.exit(1);
            }
            System.out.println("[Aetheris] Forge instalado correctamente.");
        }

        // 3. Arrancar el servidor Forge 26.3 con los argumentos recibidos
        List<String> cmd = new ArrayList<>();
        cmd.add(javaExe);
        cmd.add("@" + workDir.relativize(argsFile).toString().replace("\\", "/"));
        if (args.length == 0) {
            cmd.add("nogui");
        } else {
            cmd.addAll(Arrays.asList(args));
        }

        System.out.println("[Aetheris] Iniciando servidor hibrido...");
        Process serverProc = new ProcessBuilder(cmd)
                .directory(workDir.toFile())
                .inheritIO()
                .start();
        System.exit(serverProc.waitFor());
    }

    private static void downloadInstaller(Path dest) throws Exception {
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        HttpRequest req = HttpRequest.newBuilder(URI.create(INSTALLER_URL))
                .timeout(Duration.ofSeconds(60))
                .header("User-Agent", "Aetheris-Server/1.0")
                .GET()
                .build();
        HttpResponse<InputStream> resp = client.send(req, HttpResponse.BodyHandlers.ofInputStream());
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IllegalStateException("HTTP " + resp.statusCode() + " descargando " + INSTALLER_URL);
        }
        try (InputStream in = resp.body()) {
            Files.copy(in, dest, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
