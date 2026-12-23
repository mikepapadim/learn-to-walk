package demo.walk;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import io.quarkus.websockets.next.OnClose;
import io.quarkus.websockets.next.OnOpen;
import io.quarkus.websockets.next.OnTextMessage;
import io.quarkus.websockets.next.WebSocket;
import io.quarkus.websockets.next.WebSocketConnection;
import io.vertx.core.buffer.Buffer;
import jakarta.inject.Inject;
import tools.jackson.databind.ObjectMapper;

/** Sends the page the races, and takes what somebody does to the creatures. */
@WebSocket(path = "/nursery")
public class NurserySocket {

    private static final Map<String, Nursery.Page> PAGES = new ConcurrentHashMap<>();

    @Inject
    Nursery nursery;

    @Inject
    ObjectMapper json;

    @OnOpen
    void open(WebSocketConnection connection) {
        var busy = new AtomicBoolean();
        var page = new Nursery.Page() {
            @Override
            public void hear(Object news) {
                connection.sendText(json.writeValueAsString(news)).subscribe().with(done -> { }, failed -> { });
            }

            @Override
            public void see(byte[] picture) {
                if (busy.compareAndSet(false, true)) { // a slow page misses some
                    connection.sendBinary(Buffer.buffer(picture)).subscribe().with(done -> busy.set(false), failed -> busy.set(false));
                }
            }
        };
        PAGES.put(connection.id(), page);
        nursery.watch(page);
    }

    @OnClose
    void close(WebSocketConnection connection) {
        var page = PAGES.remove(connection.id());
        if (page != null) {
            nursery.leave(page);
        }
    }

    /** body SSS/M.M; world gravity hills; push runner x y dx dy; pause 0 or 1; race; forget. */
    @OnTextMessage
    void act(String message) {
        String[] word = message.split(" ");
        try {
            switch (word[0]) {
                case "body" -> nursery.paint(word[1]);
                case "world" -> nursery.world(Float.parseFloat(word[1]), Float.parseFloat(word[2]));
                case "push" -> nursery.push(Integer.parseInt(word[1]), Float.parseFloat(word[2]), Float.parseFloat(word[3]), Float.parseFloat(word[4]), Float.parseFloat(word[5]));
                case "pause" -> nursery.pause(word[1].equals("1"));
                case "forget" -> nursery.forget();
                case "race" -> nursery.raceAgain();
                default -> {
                }
            }
        } catch (IllegalArgumentException | ArrayIndexOutOfBoundsException e) {
            // not something that can be done
        }
    }
}
