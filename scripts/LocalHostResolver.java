import java.net.*;
import java.net.spi.*;
import java.util.stream.Stream;

/** Keep Ghidra's local file IDs and logging independent of mDNS availability. */
public final class LocalHostResolver extends InetAddressResolverProvider {
    @Override public String name() {return "revguide-local";}
    @Override public InetAddressResolver get(Configuration config) {
        var system = config.builtinResolver();
        var local = config.lookupLocalHostName();
        return new InetAddressResolver() {
            public Stream<InetAddress> lookupByName(String name,LookupPolicy policy)
                    throws UnknownHostException {
                if (!name.equalsIgnoreCase(local)) return system.lookupByName(name,policy);
                return Stream.of(InetAddress.getByAddress(name,InetAddress.getLoopbackAddress().getAddress()));
            }
            public String lookupByAddress(byte[] address) throws UnknownHostException {
                return system.lookupByAddress(address);
            }
        };
    }
}
