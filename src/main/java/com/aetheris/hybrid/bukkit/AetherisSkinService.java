package com.aetheris.hybrid.bukkit;

import com.google.common.collect.LinkedHashMultimap;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Type;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Servicio nativo de skins para Aetheris (NeoForge y Forge 26.3).
 * Soporta cuentas Premium / NameMC (por nombre de usuario o URL de NameMC),
 * Skindex (URL de skin o descarga) y cualquier URL PNG directa via MineSkin API.
 * Funciona automaticamente al entrar al servidor sin requerir plugins externos.
 */
public final class AetherisSkinService {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final HttpClient HTTP = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build();
    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "Aetheris-Skin-Worker");
        t.setDaemon(true);
        return t;
    });

    private static final long AUTO_CACHE_TTL_MS = 24L * 60L * 60L * 1000L; // 24 horas
    private static final Pattern SKINDEX_URL = Pattern.compile("https?://(?:www\\.)?minecraftskins\\.com/skin/(?:download/)?(\\d+)(?:/[^\\s]*)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern NAMEMC_SKIN_URL = Pattern.compile("https?://(?:[a-z]{2}\\.)?namemc\\.com/skin/([a-fA-F0-9]+)(?:[/?#][^\\s]*)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern NAMEMC_PROFILE_URL = Pattern.compile("https?://(?:[a-z]{2}\\.)?namemc\\.com/profile/([^/?#\\s]+)", Pattern.CASE_INSENSITIVE);

    private static final File CACHE_FILE = new File("plugins/AetherisSkins/cache.json");
    private static final Map<String, SkinEntry> CACHE = new ConcurrentHashMap<>();
    private static volatile boolean cacheLoaded = false;
    private static Field gameProfileField = null;

    public static final class SkinEntry {
        public String value;
        public String signature;
        public String source;
        public boolean customOverride;
        public long timestamp;

        public SkinEntry() {}

        public SkinEntry(String value, String signature, String source, boolean customOverride) {
            this.value = value;
            this.signature = signature;
            this.source = source;
            this.customOverride = customOverride;
            this.timestamp = System.currentTimeMillis();
        }
    }

    private AetherisSkinService() {}

    public static void initNotice() {
        ensureCacheLoaded();
        System.out.println("[AetherisSkins] Sistema nativo de skins activo (Premium / NameMC / Skindex + comando /skin).");
    }

    public static void registerCommand(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("skin")
            .then(Commands.literal("reset")
                .executes(ctx -> {
                    ServerPlayer sp = ctx.getSource().getPlayerOrException();
                    String key = sp.getGameProfile().name().toLowerCase();
                    CACHE.remove(key);
                    saveCacheAsync();
                    ctx.getSource().sendSuccess(() -> Component.literal("§e[AetherisSkins] Restableciendo tu skin desde NameMC/Mojang..."), false);
                    resolveAndApplyAsync(ctx.getSource().getServer(), sp, sp.getGameProfile().name(), false, true);
                    return 1;
                }))
            .then(Commands.argument("target", StringArgumentType.greedyString())
                .executes(ctx -> {
                    ServerPlayer sp = ctx.getSource().getPlayerOrException();
                    String target = StringArgumentType.getString(ctx, "target").trim();
                    if (target.isEmpty()) {
                        ctx.getSource().sendFailure(Component.literal("§cUso: /skin <nombre_premium | url_skindex | url_namemc | reset>"));
                        return 0;
                    }
                    ctx.getSource().sendSuccess(() -> Component.literal("§e[AetherisSkins] Buscando y aplicando skin: §f" + target + "§e..."), false);
                    resolveAndApplyAsync(ctx.getSource().getServer(), sp, target, true, true);
                    return 1;
                }))
            .executes(ctx -> {
                ctx.getSource().sendSuccess(() -> Component.literal(
                    "§b[AetherisSkins] Uso:\n" +
                    "§f/skin <jugador> §7- Usa la skin Premium/NameMC de un jugador\n" +
                    "§f/skin <url_skindex_o_namemc> §7- Usa una skin de Skindex, NameMC o PNG\n" +
                    "§f/skin reset §7- Vuelve a tu skin original"
                ), false);
                return 1;
            })
        );
    }

    /**
     * Se ejecuta automaticamente cuando un jugador entra al servidor.
     */
    public static void onPlayerJoin(MinecraftServer server, ServerPlayer sp) {
        if (server == null || sp == null) return;
        ensureCacheLoaded();

        String playerName = sp.getGameProfile().name();
        String key = playerName.toLowerCase();
        SkinEntry cached = CACHE.get(key);

        // Si tiene una skin personalizada guardada (por /skin), siempre se aplica incluso en modo premium
        if (cached != null && cached.customOverride && cached.value != null && !cached.value.isEmpty()) {
            applySkinTextures(server, sp, cached.value, cached.signature);
            System.out.println("[AetherisSkins] Skin personalizada aplicada automaticamente para " + playerName + " (" + cached.source + ").");
            return;
        }

        // Si ya trae texturas validas de sesion online-mode, no es necesario buscar
        Collection<Property> existing = sp.getGameProfile().properties().get("textures");
        if (existing != null && !existing.isEmpty()) {
            return;
        }

        // Si hay cache reciente de Mojang/NameMC, aplicarla al instante
        if (cached != null && cached.value != null && (System.currentTimeMillis() - cached.timestamp) < AUTO_CACHE_TTL_MS) {
            applySkinTextures(server, sp, cached.value, cached.signature);
            System.out.println("[AetherisSkins] Skin cacheada (NameMC/Mojang) aplicada para " + playerName + ".");
            return;
        }

        // Resolucion asincrona automatica desde Mojang / NameMC
        resolveAndApplyAsync(server, sp, playerName, false, false);
    }

    private static void resolveAndApplyAsync(MinecraftServer server, ServerPlayer sp, String input, boolean isCustomOverride, boolean notifyPlayer) {
        final UUID targetUuid = sp.getUUID();
        final String ownerName = sp.getGameProfile().name();

        EXECUTOR.submit(() -> {
            try {
                SkinEntry resolved = resolveSkinInput(input, isCustomOverride);
                if (resolved == null || resolved.value == null || resolved.value.isEmpty()) {
                    if (notifyPlayer) {
                        server.execute(() -> {
                            ServerPlayer live = server.getPlayerList().getPlayer(targetUuid);
                            if (live != null) {
                                live.sendSystemMessage(Component.literal("§c[AetherisSkins] No se pudo obtener una skin valida para: §f" + input));
                            }
                        });
                    }
                    return;
                }

                CACHE.put(ownerName.toLowerCase(), resolved);
                saveCacheAsync();

                server.execute(() -> {
                    ServerPlayer live = server.getPlayerList().getPlayer(targetUuid);
                    if (live == null) return;
                    boolean ok = applySkinTextures(server, live, resolved.value, resolved.signature);
                    if (ok) {
                        System.out.println("[AetherisSkins] Skin aplicada para " + ownerName + " (fuente: " + resolved.source + ").");
                        if (notifyPlayer) {
                            live.sendSystemMessage(Component.literal("§a[AetherisSkins] Skin actualizada (" + resolved.source + "). Si no ves tu propia mano/cabeza actualizada, reconecta o cambia de dimension."));
                        }
                    }
                });
            } catch (Exception e) {
                if (notifyPlayer) {
                    server.execute(() -> {
                        ServerPlayer live = server.getPlayerList().getPlayer(targetUuid);
                        if (live != null) {
                            live.sendSystemMessage(Component.literal("§c[AetherisSkins] Error al obtener skin: " + e.getMessage()));
                        }
                    });
                }
            }
        });
    }

    private static SkinEntry resolveSkinInput(String input, boolean isCustomOverride) throws Exception {
        String trimmed = input.trim();

        // 1. URL de perfil de NameMC -> extraer nombre de usuario
        Matcher namemcProfile = NAMEMC_PROFILE_URL.matcher(trimmed);
        if (namemcProfile.matches()) {
            String user = namemcProfile.group(1);
            return fetchMojangSkin(user, isCustomOverride);
        }

        // 2. URL de skin de Skindex -> descargar via MineSkin
        Matcher skindex = SKINDEX_URL.matcher(trimmed);
        if (skindex.matches()) {
            String skinId = skindex.group(1);
            String downloadUrl = "https://www.minecraftskins.com/skin/download/" + skinId;
            return signUrlWithMineSkin(downloadUrl, "Skindex #" + skinId, isCustomOverride);
        }

        // 3. URL de skin de NameMC -> convertir a PNG directo y firmar via MineSkin
        Matcher namemcSkin = NAMEMC_SKIN_URL.matcher(trimmed);
        if (namemcSkin.matches()) {
            String hash = namemcSkin.group(1);
            String pngUrl = "https://s.namemc.com/i/" + hash + ".png";
            return signUrlWithMineSkin(pngUrl, "NameMC #" + hash, isCustomOverride);
        }

        // 4. Cualquier URL HTTP/HTTPS directa (s.namemc.com, textures.minecraft.net, png, etc.)
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            return signUrlWithMineSkin(trimmed, "URL Externa", isCustomOverride);
        }

        // 5. Nombre de usuario Premium / NameMC
        return fetchMojangSkin(trimmed, isCustomOverride);
    }

    private static SkinEntry fetchMojangSkin(String username, boolean isCustomOverride) throws Exception {
        String encoded = URLEncoder.encode(username, StandardCharsets.UTF_8);
        HttpRequest uuidReq = HttpRequest.newBuilder()
            .uri(URI.create("https://api.mojang.com/users/profiles/minecraft/" + encoded))
            .timeout(Duration.ofSeconds(8))
            .header("User-Agent", "Aetheris-Skins/1.0")
            .GET()
            .build();
        HttpResponse<String> uuidResp = HTTP.send(uuidReq, HttpResponse.BodyHandlers.ofString());
        if (uuidResp.statusCode() != 200 || uuidResp.body() == null || uuidResp.body().isBlank()) {
            return null;
        }
        JsonObject uuidJson = JsonParser.parseString(uuidResp.body()).getAsJsonObject();
        if (!uuidJson.has("id")) return null;
        String uuid = uuidJson.get("id").getAsString();
        String canonicalName = uuidJson.has("name") ? uuidJson.get("name").getAsString() : username;

        HttpRequest profReq = HttpRequest.newBuilder()
            .uri(URI.create("https://sessionserver.mojang.com/session/minecraft/profile/" + uuid + "?unsigned=false"))
            .timeout(Duration.ofSeconds(8))
            .header("User-Agent", "Aetheris-Skins/1.0")
            .GET()
            .build();
        HttpResponse<String> profResp = HTTP.send(profReq, HttpResponse.BodyHandlers.ofString());
        if (profResp.statusCode() != 200 || profResp.body() == null || profResp.body().isBlank()) {
            return null;
        }
        JsonObject profJson = JsonParser.parseString(profResp.body()).getAsJsonObject();
        JsonArray props = profJson.getAsJsonArray("properties");
        if (props == null) return null;

        for (int i = 0; i < props.size(); i++) {
            JsonObject p = props.get(i).getAsJsonObject();
            if ("textures".equals(p.get("name").getAsString())) {
                String value = p.get("value").getAsString();
                String signature = p.has("signature") && !p.get("signature").isJsonNull() ? p.get("signature").getAsString() : null;
                return new SkinEntry(value, signature, "Mojang/NameMC (" + canonicalName + ")", isCustomOverride);
            }
        }
        return null;
    }

    private static SkinEntry signUrlWithMineSkin(String skinImageUrl, String sourceLabel, boolean isCustomOverride) throws Exception {
        JsonObject body = new JsonObject();
        body.addProperty("url", skinImageUrl);
        body.addProperty("visibility", 1);

        HttpRequest req = HttpRequest.newBuilder()
            .uri(URI.create("https://api.mineskin.org/generate/url"))
            .timeout(Duration.ofSeconds(20))
            .header("Content-Type", "application/json")
            .header("User-Agent", "Aetheris-Skins/1.0")
            .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body), StandardCharsets.UTF_8))
            .build();

        HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() < 200 || resp.statusCode() >= 300 || resp.body() == null) {
            throw new IllegalStateException("MineSkin HTTP " + resp.statusCode());
        }

        JsonObject json = JsonParser.parseString(resp.body()).getAsJsonObject();
        if (!json.has("data")) return null;
        JsonObject data = json.getAsJsonObject("data");
        if (!data.has("texture")) return null;
        JsonObject texture = data.getAsJsonObject("texture");
        String value = texture.get("value").getAsString();
        String signature = texture.has("signature") && !texture.get("signature").isJsonNull() ? texture.get("signature").getAsString() : null;
        return new SkinEntry(value, signature, sourceLabel, isCustomOverride);
    }

    public static boolean applySkinTextures(MinecraftServer server, ServerPlayer sp, String value, String signature) {
        if (sp == null || value == null || value.isEmpty()) return false;
        try {
            GameProfile current = sp.getGameProfile();
            LinkedHashMultimap<String, Property> map = LinkedHashMultimap.create(current.properties());
            map.removeAll("textures");
            map.put("textures", new Property("textures", value, signature));

            GameProfile updated = new GameProfile(current.id(), current.name(), new PropertyMap(map));
            Field gpField = resolveGameProfileField();
            if (gpField == null) return false;
            gpField.set(sp, updated);

            if (server != null) {
                ClientboundPlayerInfoRemovePacket removePacket = new ClientboundPlayerInfoRemovePacket(List.of(sp.getUUID()));
                ClientboundPlayerInfoUpdatePacket addPacket = ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(sp));
                for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
                    if (viewer == sp || viewer.connection == null) continue;
                    viewer.connection.send(removePacket);
                    viewer.connection.send(addPacket);
                }
            }
            return true;
        } catch (Throwable t) {
            System.err.println("[AetherisSkins] Error aplicando GameProfile: " + t.getMessage());
            return false;
        }
    }

    private static Field resolveGameProfileField() {
        if (gameProfileField != null) return gameProfileField;
        try {
            Field f = Player.class.getDeclaredField("gameProfile");
            f.setAccessible(true);
            gameProfileField = f;
            return f;
        } catch (NoSuchFieldException ignored) {
            for (Field f : Player.class.getDeclaredFields()) {
                if (f.getType() == GameProfile.class) {
                    f.setAccessible(true);
                    gameProfileField = f;
                    return f;
                }
            }
        }
        return null;
    }

    private static synchronized void ensureCacheLoaded() {
        if (cacheLoaded) return;
        cacheLoaded = true;
        if (!CACHE_FILE.exists()) return;
        try (FileReader reader = new FileReader(CACHE_FILE, StandardCharsets.UTF_8)) {
            Type type = new TypeToken<Map<String, SkinEntry>>() {}.getType();
            Map<String, SkinEntry> loaded = GSON.fromJson(reader, type);
            if (loaded != null) {
                CACHE.putAll(loaded);
            }
        } catch (Exception ignored) {
        }
    }

    private static void saveCacheAsync() {
        EXECUTOR.submit(() -> {
            synchronized (CACHE_FILE) {
                try {
                    File parent = CACHE_FILE.getParentFile();
                    if (parent != null && !parent.exists()) parent.mkdirs();
                    try (FileWriter writer = new FileWriter(CACHE_FILE, StandardCharsets.UTF_8)) {
                        GSON.toJson(CACHE, writer);
                    }
                } catch (Exception ignored) {
                }
            }
        });
    }
}
