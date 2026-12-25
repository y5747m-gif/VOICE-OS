package ai.faresblur.shield;

import android.net.VpnService;
import android.os.ParcelFileDescriptor;

/**
 * Creates the DNS-only tunnel for the domain filter.
 *
 * {@code VpnService.Builder} is a non-static inner class of {@code VpnService} in the
 * platform, so it can only be constructed from an enclosing service instance. Java
 * spells that as {@code service.new Builder()}; doing it here keeps the Kotlin side
 * simple and keeps the route/DNS policy in one visible place.
 */
public final class Tunnel {

    private Tunnel() {
    }

    /**
     * @param service     the running {@link VpnService} that owns the tunnel
     * @param session     the session name shown in the VPN settings
     * @param mtu         tunnel MTU
     * @param routes      IPv4 resolver addresses, each routed as a /32
     * @param dnsServers  resolvers advertised to apps that ask the system for one
     * @return the tunnel descriptor, or {@code null} when the platform refused it
     */
    public static ParcelFileDescriptor establish(
            VpnService service,
            String session,
            int mtu,
            String[] routes,
            String[] dnsServers) {
        VpnService.Builder builder = service.new Builder();
        builder.setSession(session);
        builder.setMtu(mtu);
        for (String route : routes) {
            builder.addRoute(route, 32);
        }
        for (String server : dnsServers) {
            builder.addDnsServer(server);
        }
        return builder.establish();
    }
}
