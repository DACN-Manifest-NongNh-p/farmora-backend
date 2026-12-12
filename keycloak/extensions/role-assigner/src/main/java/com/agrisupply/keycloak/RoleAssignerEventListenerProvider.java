package com.agrisupply.keycloak;

import java.util.Set;

import org.jboss.logging.Logger;
import org.keycloak.events.Event;
import org.keycloak.events.EventListenerProvider;
import org.keycloak.events.EventType;
import org.keycloak.events.admin.AdminEvent;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.RealmModel;
import org.keycloak.models.RoleModel;
import org.keycloak.models.UserModel;

/**
 * Grants the realm role matching the {@code account_type} a user picked on the registration form: BUYER or SUPPLIER.
 * One account holds one Farmora role (SRD01-D02): nothing is granted to an account that already has one, and the
 * role is granted once, at registration; editing {@code account_type} later does not change roles.
 */
public class RoleAssignerEventListenerProvider implements EventListenerProvider {

    private static final Logger LOG = Logger.getLogger(RoleAssignerEventListenerProvider.class);

    static final String ACCOUNT_TYPE_ATTRIBUTE = "account_type";
    /** Roles a person can pick at registration. */
    static final Set<String> SELF_REGISTERED_ROLES = Set.of("BUYER", "SUPPLIER");
    /** Every Farmora role; an account holds at most one of them. */
    static final Set<String> FARMORA_ROLES = Set.of("BUYER", "SUPPLIER", "COORDINATOR", "ADMIN");

    private final KeycloakSession session;

    public RoleAssignerEventListenerProvider(KeycloakSession session) {
        this.session = session;
    }

    @Override
    public void onEvent(Event event) {
        if (event.getType() != EventType.REGISTER || event.getUserId() == null) {
            return;
        }
        RealmModel realm = session.realms().getRealm(event.getRealmId());
        if (realm == null) {
            return;
        }
        UserModel user = session.users().getUserById(realm, event.getUserId());
        if (user == null) {
            return;
        }
        String accountType = user.getFirstAttribute(ACCOUNT_TYPE_ATTRIBUTE);
        if (accountType == null || !SELF_REGISTERED_ROLES.contains(accountType)) {
            LOG.warnf("User %s registered without a valid account_type (%s); no role granted", user.getUsername(), accountType);
            return;
        }
        boolean hasRole = user.getRealmRoleMappingsStream().anyMatch(role -> FARMORA_ROLES.contains(role.getName()));
        if (hasRole) {
            LOG.infof("User %s already has a Farmora role; %s not granted", user.getUsername(), accountType);
            return;
        }
        RoleModel role = realm.getRole(accountType);
        if (role == null) {
            LOG.errorf("Realm %s has no role %s; user %s left without a role", realm.getName(), accountType, user.getUsername());
            return;
        }
        user.grantRole(role);
        LOG.infof("Granted %s to %s at registration", accountType, user.getUsername());
    }

    @Override
    public void onEvent(AdminEvent event, boolean includeRepresentation) {
        // Accounts an admin creates get their role from the admin.
    }

    @Override
    public void close() {
    }
}
