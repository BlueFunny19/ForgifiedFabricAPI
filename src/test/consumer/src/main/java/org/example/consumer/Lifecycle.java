package org.example.consumer;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;

public final class Lifecycle {
    public static Event<ServerLifecycleEvents.ServerStarted> onStart() {
        return ServerLifecycleEvents.SERVER_STARTED;
    }
}
