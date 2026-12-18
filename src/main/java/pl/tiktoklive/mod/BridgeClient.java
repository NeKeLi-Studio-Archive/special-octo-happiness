package pl.tiktoklive.mod;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Klient WebSocket do mostka Node.js. Uzywa tylko JDK (zero dodatkowych bibliotek).
 * Sam sie laczy ponownie, dopoki nie wywolasz stop().
 */
public class BridgeClient implements WebSocket.Listener {
	private final String url;
	private final Consumer<JsonObject> onEvent;
	private final Consumer<String> onStatus;
	private final HttpClient http = HttpClient.newHttpClient();
	private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
		Thread t = new Thread(r, "tiktoklive-bridge");
		t.setDaemon(true);
		return t;
	});
	private final StringBuilder buffer = new StringBuilder();

	private volatile WebSocket socket;
	private volatile boolean running;
	private volatile String username = "";
	private int attempt;

	public BridgeClient(String url, Consumer<JsonObject> onEvent, Consumer<String> onStatus) {
		this.url = url;
		this.onEvent = onEvent;
		this.onStatus = onStatus;
	}

	public void start(String username) {
		this.username = username;
		this.running = true;
		this.attempt = 0;
		connect();
	}

	public void stop() {
		running = false;
		WebSocket s = socket;
		if (s != null) {
			try {
				JsonObject o = new JsonObject();
				o.addProperty("type", "disconnect");
				s.sendText(o.toString(), true);
				s.sendClose(WebSocket.NORMAL_CLOSURE, "bye");
			} catch (Exception ignored) {
			}
		}
		scheduler.shutdownNow();
	}

	public boolean isOpen() {
		WebSocket s = socket;
		return s != null && !s.isOutputClosed() && !s.isInputClosed();
	}

	private void connect() {
		if (!running) return;
		http.newWebSocketBuilder()
				.connectTimeout(Duration.ofSeconds(5))
				.buildAsync(URI.create(url), this)
				.exceptionally(ex -> {
					onStatus.accept("Nie moge polaczyc z mostkiem (" + url + "). Czy 'npm start' dziala?");
					scheduleReconnect();
					return null;
				});
	}

	private void scheduleReconnect() {
		if (!running || scheduler.isShutdown()) return;
		long delay = Math.min(30, 2L << Math.min(attempt++, 4));
		scheduler.schedule(this::connect, delay, TimeUnit.SECONDS);
	}

	@Override
	public void onOpen(WebSocket ws) {
		socket = ws;
		attempt = 0;
		JsonObject o = new JsonObject();
		o.addProperty("type", "connect");
		o.addProperty("username", username);
		ws.sendText(o.toString(), true);
		ws.request(1);
	}

	@Override
	public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
		buffer.append(data);
		if (last) {
			String msg = buffer.toString();
			buffer.setLength(0);
			try {
				JsonObject obj = JsonParser.parseString(msg).getAsJsonObject();
				onEvent.accept(obj);
			} catch (Exception e) {
				TikTokLiveMod.LOGGER.warn("Zly komunikat z mostka: {}", msg, e);
			}
		}
		ws.request(1);
		return null;
	}

	@Override
	public CompletionStage<?> onClose(WebSocket ws, int statusCode, String reason) {
		onStatus.accept("Rozlaczono z mostkiem.");
		scheduleReconnect();
		return null;
	}

	@Override
	public void onError(WebSocket ws, Throwable error) {
		onStatus.accept("Blad polaczenia z mostkiem: " + error.getMessage());
		scheduleReconnect();
	}
}
