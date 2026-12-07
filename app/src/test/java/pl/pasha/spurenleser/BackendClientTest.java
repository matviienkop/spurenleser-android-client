package pl.pasha.spurenleser;

import org.junit.Test;
import static org.junit.Assert.*;

public class BackendClientTest {
    @Test public void serverAddressMatchesFirmwareFormat() {
        assertEquals("https://tracker.pmat.pp.ua",BackendClient.normalizeServer(" HTTPS://tracker.pmat.pp.ua/ "));
        assertEquals("https://example.test:8443/api",BackendClient.normalizeServer("https://example.test:8443/api/"));
    }
    @Test public void rejectsAddressesThatCouldLeakCredentialsOrChangeRouting() {
        for(String url:new String[]{"http://example.test","https://user:pass@example.test","https://example.test?token=x","https://example.test#fragment","https:///broken","https://"+"a".repeat(130)}) {
            assertThrows(IllegalArgumentException.class,()->BackendClient.normalizeServer(url));
        }
    }
}
