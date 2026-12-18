package com.custom.stasisrod;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;

public class PluginUpdater {

    private static final String RELEASE_URL = "https://github.com";

    public static void downloadUpdate(JavaPlugin plugin, CommandSender sender, File currentJarFile) {
        sender.sendMessage(Component.text("Checking GitHub for the latest StasisRod update...", NamedTextColor.YELLOW));

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                HttpClient client = HttpClient.newBuilder()
                        .followRedirects(HttpClient.Redirect.ALWAYS)
                        .connectTimeout(Duration.ofSeconds(15))
                        .build();

                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(RELEASE_URL))
                        .header("User-Agent", "StasisRod-Updater")
                        .GET()
                        .build();

                HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());

                if (response.statusCode() != 200) {
                    int code = response.statusCode();
                    Bukkit.getScheduler().runTask(plugin, () ->
                            sender.sendMessage(Component.text("Update failed (HTTP " + code + "). Make sure your GitHub repo is Public!", NamedTextColor.RED))
                    );
                    return;
                }

                File updateFolder = Bukkit.getUpdateFolderFile();
                if (!updateFolder.exists()) {
                    updateFolder.mkdirs();
                }

                Path targetPath = new File(updateFolder, currentJarFile.getName()).toPath();
                try (InputStream in = response.body()) {
                    Files.copy(in, targetPath, StandardCopyOption.REPLACE_EXISTING);
                }

                Bukkit.getScheduler().runTask(plugin, () ->
                        sender.sendMessage(Component.text("Update downloaded! Restart your server to apply it (data & LuckPerms stay safe).", NamedTextColor.GREEN))
                );
            } catch (Exception e) {
                String err = e.getMessage();
                Bukkit.getScheduler().runTask(plugin, () ->
                        sender.sendMessage(Component.text("Update error: " + err, NamedTextColor.RED))
                );
            }
        });
    }
}
