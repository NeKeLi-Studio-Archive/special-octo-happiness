package pl.tiktoklive.mod;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Konfiguracja w config/tiktoklive.json.
 * Wszystkie akcje to zwykle komendy Minecrafta (bez slasha), wiec mozesz zrobic z nimi co chcesz.
 * Placeholdery: {user} {nickname} {comment} {gift} {count} {coins}
 */
public class TikTokConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	/** Adres mostka Node.js. */
	public String bridgeUrl = "ws://127.0.0.1:8765";
	/** Nick streamera (bez @). Jesli ustawiony i autoConnect=true, laczy sie przy starcie swiata. */
	public String username = "";
	public boolean autoConnect = false;

	/** Pokazuj komentarze z live na czacie w grze. */
	public boolean showChat = true;

	/** Komendy na kazdy follow / share / (co likesEvery lajkow). */
	public List<String> onFollow = List.of("execute at @a run summon minecraft:firework_rocket ~ ~2 ~");
	public List<String> onShare = List.of();
	public List<String> onLike = List.of();
	public int likesEvery = 50;

	/** Komendy dla konkretnego prezentu (nazwa dokladnie jak na TikToku, np. "Rose"). */
	public Map<String, List<String>> onGift = defaultGifts();

	/** Komendy dla prezentow bez wpisu powyzej. Pusta lista = tylko info na czacie. */
	public List<String> onAnyGift = List.of();

	/** Komentarz zaczynajacy sie od klucza odpala komendy (np. "!zombie"). */
	public Map<String, List<String>> onCommentKeyword = defaultKeywords();

	private static Map<String, List<String>> defaultGifts() {
		// Animacje w grze: duzy napis na srodku ekranu (title) + czasteczki + dzwiek.
		Map<String, List<String>> m = new LinkedHashMap<>();
		m.put("Rose", List.of(
				"title @a times 5 50 15",
				"title @a subtitle {\"text\":\"{user} x{count}\",\"color\":\"yellow\"}",
				"title @a title {\"text\":\"🌹 ROSE!\",\"color\":\"red\"}",
				"execute at @a run particle minecraft:heart ~ ~2 ~ 1.5 1 1.5 0.1 40",
				"execute at @a run playsound minecraft:entity.player.levelup master @a ~ ~ ~ 1 1",
				"execute at @a run summon minecraft:zombie ~ ~ ~"));
		m.put("TikTok", List.of(
				"title @a times 5 50 15",
				"title @a subtitle {\"text\":\"{user}\",\"color\":\"aqua\"}",
				"title @a title {\"text\":\"💥 CREEPER!\",\"color\":\"green\"}",
				"execute at @a run particle minecraft:explosion ~ ~1 ~ 1 1 1 0 10",
				"execute at @a run playsound minecraft:entity.creeper.primed master @a ~ ~ ~ 1 1",
				"execute at @a run summon minecraft:creeper ~ ~ ~"));
		m.put("Finger Heart", List.of(
				"title @a times 5 40 10",
				"title @a title {\"text\":\"💎 {user} daje diament\",\"color\":\"aqua\"}",
				"execute at @a run particle minecraft:happy_villager ~ ~1 ~ 1 1 1 0.1 30",
				"give @a minecraft:diamond 1"));
		m.put("Galaxy", List.of(
				"title @a times 10 80 20",
				"title @a subtitle {\"text\":\"od {user}\",\"color\":\"light_purple\"}",
				"title @a title {\"text\":\"⚡ GALAKTYKA ⚡\",\"color\":\"gold\",\"bold\":true}",
				"execute at @a run particle minecraft:end_rod ~ ~2 ~ 3 2 3 0.1 200",
				"execute at @a run playsound minecraft:entity.lightning_bolt.thunder master @a ~ ~ ~ 1 1",
				"execute at @a run summon minecraft:lightning_bolt ~ ~ ~"));
		return m;
	}

	private static Map<String, List<String>> defaultKeywords() {
		Map<String, List<String>> m = new LinkedHashMap<>();
		m.put("!jedzenie", List.of("give @a minecraft:cooked_beef 4"));
		return m;
	}

	public static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve("tiktoklive.json");
	}

	public static TikTokConfig load() {
		Path p = path();
		if (Files.exists(p)) {
			try (Reader r = Files.newBufferedReader(p)) {
				TikTokConfig c = GSON.fromJson(r, TikTokConfig.class);
				if (c != null) return c;
			} catch (Exception e) {
				TikTokLiveMod.LOGGER.error("Nie moge wczytac {} - uzywam domyslnych ustawien", p, e);
			}
		}
		TikTokConfig c = new TikTokConfig();
		c.save();
		return c;
	}

	public void save() {
		try {
			Files.createDirectories(path().getParent());
			try (Writer w = Files.newBufferedWriter(path())) {
				GSON.toJson(this, w);
			}
		} catch (IOException e) {
			TikTokLiveMod.LOGGER.error("Nie moge zapisac configu", e);
		}
	}
}
