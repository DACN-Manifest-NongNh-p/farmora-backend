package com.agrisupply.keycloak;

import org.keycloak.Config;
import org.keycloak.events.EventListenerProvider;
import org.keycloak.events.EventListenerProviderFactory;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.KeycloakSessionFactory;

/** Registers the listener as {@code farmora-role-assigner}; the realm lists it in eventsListeners. */
public class RoleAssignerEventListenerProviderFactory implements EventListenerProviderFactory {

    public static final String PROVIDER_ID = "farmora-role-assigner";

    @Override
    public EventListenerProvider create(KeycloakSession session) {
        return new RoleAssignerEventListenerProvider(session);
    }

    @Override
    public void init(Config.Scope config) {
    }

    @Override
    public void postInit(KeycloakSessionFactory factory) {
    }

    @Override
    public void close() {
    }

    @Override
    public String getId() {
        return PROVIDER_ID;
    }
}
