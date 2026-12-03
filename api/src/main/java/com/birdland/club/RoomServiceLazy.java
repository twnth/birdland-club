package com.birdland.club;

import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

@Component
public class RoomServiceLazy {
    private final ApplicationContext context;
    RoomServiceLazy(ApplicationContext context) { this.context=context; }
    RoomService get() { return context.getBean(RoomService.class); }
}
