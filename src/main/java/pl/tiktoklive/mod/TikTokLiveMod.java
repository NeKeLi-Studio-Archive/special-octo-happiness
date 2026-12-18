package pl.tiktoklive.mod;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;

/**
 * Mod laczy sie z mostkiem Node.js (TikTok LIVE) i zamienia zdarzenia na komendy Minecrafta.
 * Celowo uzywa minimum API Minecrafta (komendy serwera), zeby przetrwac zmiany miedzy wersjami.
 */
public class TikTokLiveMod implements ModInitializer {
	public static final String MOD_ID = "tiktoklive";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static TikTokConfig config;
	private static BridgeClient bridge;
	private static MinecraftServer server;
	private static int likeCounter = 0;
	private static String status = "Rozlaczony";

	@Override
	public void onInitialize() {
		config = TikTokConfig.load();

		ServerLifecycleEvents.SERVER_STARTED.register(s -> {
			server = s;
			if (config.autoConnect && !config.username.isBlank()) {
				connect(config.username);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(s -> {
			disconnect();
			server = null;
		});

		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
				dispatcher.register(Commands.literal("tiktok")
						.then(Commands.literal("connect")
								.then(Commands.argument("username", StringArgumentType.word())
										.executes(ctx -> {
											CommandSourceStack src = ctx.getSource();
											if (!allowed(src)) return deny(src);
											String name = StringArgumentType.getString(ctx, "username");
											connect(name);
											src.sendSuccess(() -> Component.literal("Lacze z TikTok LIVE: @" + name), false);
											return 1;
										})))
						.then(Commands.literal("disconnect")
								.executes(ctx -> {
									CommandSourceStack src = ctx.getSource();
									if (!allowed(src)) return deny(src);
									disconnect();
									src.sendSuccess(() -> Component.literal("Rozlaczono."), false);
									return 1;
								}))
						.then(Commands.literal("reload")
								.executes(ctx -> {
									CommandSourceStack src = ctx.getSource();
									if (!allowed(src)) return deny(src);
									config = TikTokConfig.load();
									src.sendSuccess(() -> Component.literal("Przeladowano config/tiktoklive.json"), false);
									return 1;
								}))
						.then(Commands.literal("status")
								.executes(ctx -> {
									ctx.getSource().sendSuccess(() -> Component.literal("TikTok: " + status), false);
									return 1;
								}))));
	}

	/** Tylko konsola albo gra jednoosobowa (zeby randomy na serwerze nie sterowaly live). */
	private static boolean allowed(CommandSourceStack src) {
		return src.getPlayer() == null || (server != null && server.isSingleplayer());
	}

	private static int deny(CommandSourceStack src) {
		src.sendFailure(Component.literal("Ta komenda dziala tylko z konsoli lub w grze jednoosobowej."));
		return 0;
	}

	private static synchronized void connect(String username) {
		disconnect();
		likeCounter = 0;
		bridge = new BridgeClient(config.bridgeUrl, TikTokLiveMod::handleEvent, TikTokLiveMod::setStatus);
		setStatus("Lacze z @" + username + "...");
		bridge.start(username);
	}

	private static synchronized void disconnect() {
		if (bridge != null) {
			bridge.stop();
			bridge = null;
		}
		setStatus("Rozlaczony");
	}

	private static void setStatus(String s) {
		status = s;
		LOGGER.info("[TikTok] {}", s);
		MinecraftServer srv = server;
		if (srv != null) {
			srv.execute(() -> run("tellraw @a " + text("[TikTok] " + s, "gray")));
		}
	}

	// ---- zdarzenia z mostka (watek WebSocket -> przerzucamy na watek serwera) ----

	private static void handleEvent(JsonObject e) {
		MinecraftServer srv = server;
		if (srv == null) return;
		srv.execute(() -> {
			try {
				dispatch(e);
			} catch (Exception ex) {
				LOGGER.error("Blad obslugi zdarzenia {}", e, ex);
			}
		});
	}

	private static void dispatch(JsonObject e) {
		String type = str(e, "type");
		String user = str(e, "user");
		String nick = e.has("nickname") ? str(e, "nickname") : user;
		switch (type) {
			case "status" -> setStatus(str(e, "message"));
			case "chat" -> {
				String comment = str(e, "comment");
				if (config.showChat) {
					run("tellraw @a " + chat(nick, comment));
				}
				for (Map.Entry<String, List<String>> kw : config.onCommentKeyword.entrySet()) {
					if (comment.toLowerCase().startsWith(kw.getKey().toLowerCase())) {
						runAll(kw.getValue(), user, nick, comment, "", 1, 0);
					}
				}
			}
			case "gift" -> {
				String gift = str(e, "gift");
				int count = e.has("count") ? e.get("count").getAsInt() : 1;
				int coins = e.has("coins") ? e.get("coins").getAsInt() : 0;
				run("tellraw @a " + text("🎁 " + nick + " wysyla " + gift + " x" + count, "gold"));
				List<String> cmds = config.onGift.get(gift);
				if (cmds == null) cmds = config.onAnyGift;
				// powtarzamy akcje tyle razy ile prezentow (max 20 na raz, zeby nie zawiesic gry)
				for (int i = 0; i < Math.min(count, 20); i++) {
					runAll(cmds, user, nick, "", gift, count, coins);
				}
			}
			case "follow" -> {
				run("tellraw @a " + text("➕ " + nick + " zaobserwowal(a)!", "green"));
				runAll(config.onFollow, user, nick, "", "", 1, 0);
			}
			case "share" -> {
				run("tellraw @a " + text("🔁 " + nick + " udostepnil(a) live!", "aqua"));
				runAll(config.onShare, user, nick, "", "", 1, 0);
			}
			case "like" -> {
				int add = e.has("count") ? e.get("count").getAsInt() : 1;
				likeCounter += add;
				while (config.likesEvery > 0 && likeCounter >= config.likesEvery) {
					likeCounter -= config.likesEvery;
					runAll(config.onLike, user, nick, "", "", config.likesEvery, 0);
				}
			}
			default -> { }
		}
	}

	// ---- pomocnicze ----

	private static void runAll(List<String> cmds, String user, String nick, String comment, String gift, int count, int coins) {
		if (cmds == null) return;
		for (String c : cmds) {
			String cmd = c.replace("{user}", sanitize(user))
					.replace("{nickname}", sanitize(nick))
					.replace("{comment}", sanitize(comment))
					.replace("{gift}", sanitize(gift))
					.replace("{count}", String.valueOf(count))
					.replace("{coins}", String.valueOf(coins));
			run(cmd);
		}
	}

	/** Wykonuje komende jako serwer (pelne uprawnienia). */
	private static void run(String command) {
		MinecraftServer srv = server;
		if (srv == null) return;
		String cmd = command.startsWith("/") ? command.substring(1) : command;
		srv.getCommands().performPrefixedCommand(srv.createCommandSourceStack().withSuppressedOutput(), cmd);
	}

	/** Usuwa znaki, ktore moglyby wstrzyknac dodatkowe komendy/JSON z komentarza widza. */
	private static String sanitize(String s) {
		return s.replaceAll("[\\r\\n\"\\\\{}\\[\\]$]", "").trim();
	}

	private static String str(JsonObject o, String key) {
		return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : "";
	}

	private static String text(String msg, String color) {
		JsonObject o = new JsonObject();
		o.addProperty("text", msg);
		o.addProperty("color", color);
		return o.toString();
	}

	private static String chat(String nick, String comment) {
		JsonArray arr = new JsonArray();
		arr.add("");
		JsonObject a = new JsonObject();
		a.addProperty("text", "[TikTok] " + nick + ": ");
		a.addProperty("color", "light_purple");
		JsonObject b = new JsonObject();
		b.addProperty("text", comment);
		b.addProperty("color", "white");
		arr.add(a);
		arr.add(b);
		return arr.toString();
	}
}
