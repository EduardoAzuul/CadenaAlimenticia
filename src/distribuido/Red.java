package distribuido;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

// Utilidades de red para conectar dos computadoras.
public final class Red {
    private Red() {}

    // IPs (IPv4) de esta computadora en la red local: las que se le dan a la otra computadora.
    public static List<String> direccionesLocales() {
        List<String> ips = new ArrayList<>();
        try {
            for (NetworkInterface interfaz : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!interfaz.isUp() || interfaz.isLoopback() || interfaz.isVirtual()) continue;
                String nombre = interfaz.getName();
                // Puentes de Docker / VMs: no sirven para que otra computadora llegue aquí.
                if (nombre.startsWith("docker") || nombre.startsWith("br-") || nombre.startsWith("veth")
                        || nombre.startsWith("virbr")) continue;
                for (InetAddress dir : Collections.list(interfaz.getInetAddresses())) {
                    if (dir instanceof Inet4Address && !dir.isLoopbackAddress()) {
                        ips.add(dir.getHostAddress());
                    }
                }
            }
        } catch (SocketException ignored) {
        }
        if (ips.isEmpty()) ips.add("127.0.0.1");
        return ips;
    }
}
