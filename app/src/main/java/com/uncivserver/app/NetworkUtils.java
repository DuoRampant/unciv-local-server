package com.uncivserver.app;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Helpers for discovering the addresses clients can use to reach this phone. */
public final class NetworkUtils {

    private NetworkUtils() {
    }

    /**
     * Returns every non-loopback IPv4 address currently configured on this
     * device. When the phone is acting as a Wi-Fi hotspot, one of these is the
     * hotspot gateway address (for example <code>192.168.43.1</code> on
     * stock Android) that the other players must point Unciv at.
     */
    public static List<String> getIpv4Addresses() {
        List<String> result = new ArrayList<String>();
        try {
            for (NetworkInterface networkInterface : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!networkInterface.isUp()) continue;
                if (networkInterface.isLoopback()) continue;
                for (InetAddress address : Collections.list(networkInterface.getInetAddresses())) {
                    if (address instanceof Inet4Address
                            && !address.isLoopbackAddress()
                            && !address.isLinkLocalAddress()) {
                        result.add(address.getHostAddress());
                    }
                }
            }
        } catch (SocketException ignored) {
            // The UI will simply show nothing for this section.
        }
        return result;
    }

    /** Full URLs of the form <code>http://&lt;ip&gt;:&lt;port&gt;</code> for this device. */
    public static List<String> getServerUrls(int port) {
        List<String> urls = new ArrayList<String>();
        for (String ip : getIpv4Addresses()) {
            urls.add("http://" + ip + ":" + port);
        }
        return urls;
    }
}
