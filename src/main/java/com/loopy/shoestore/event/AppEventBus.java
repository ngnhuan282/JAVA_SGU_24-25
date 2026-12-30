package com.loopy.shoestore.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Lightweight thread-safe Event Bus (Observer Pattern) used to keep UI panels
 * synchronized when catalog, inventory, orders, or shifts change.
 */
public class AppEventBus {

    private static final Logger log = LoggerFactory.getLogger(AppEventBus.class);

    private final Map<Class<?>, List<Consumer<?>>> listeners = new ConcurrentHashMap<>();

    public <T> void subscribe(Class<T> eventType, Consumer<T> listener) {
        listeners.computeIfAbsent(eventType, k -> new CopyOnWriteArrayList<>()).add(listener);
    }

    public <T> void unsubscribe(Class<T> eventType, Consumer<T> listener) {
        List<Consumer<?>> list = listeners.get(eventType);
        if (list != null) {
            list.remove(listener);
        }
    }

    @SuppressWarnings("unchecked")
    public <T> void publish(T event) {
        if (event == null) {
            return;
        }
        List<Consumer<?>> list = listeners.get(event.getClass());
        if (list == null || list.isEmpty()) {
            return;
        }
        for (Consumer<?> rawListener : list) {
            try {
                ((Consumer<T>) rawListener).accept(event);
            } catch (Exception ex) {
                log.error("Event listener failed for {}", event.getClass().getSimpleName(), ex);
            }
        }
    }
}
