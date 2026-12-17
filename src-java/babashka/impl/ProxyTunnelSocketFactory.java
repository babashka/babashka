package babashka.impl;

import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.net.SocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;

/**
 * Socket factory for an HttpsURLConnection opened with Proxy.NO_PROXY.
 * Connects through an HTTP proxy that requires Basic authentication.
 */
public class ProxyTunnelSocketFactory extends SSLSocketFactory {

    private static final int MAX_RESPONSE_LENGTH = 65536;

    private final String proxyHost;
    private final int proxyPort;
    private final String authorization;
    private final SSLSocketFactory tls;

    public ProxyTunnelSocketFactory(String proxyHost, int proxyPort, String user, String password)
            throws NoSuchAlgorithmException {
        this.proxyHost = proxyHost;
        this.proxyPort = proxyPort;
        this.authorization = "Basic " + Base64.getEncoder()
                .encodeToString((user + ":" + password).getBytes(StandardCharsets.UTF_8));
        this.tls = SSLContext.getDefault().getSocketFactory();
    }

    private class TunnelSocket extends Socket {

        TunnelSocket() {
            super(Proxy.NO_PROXY);
        }

        @Override
        public void connect(SocketAddress target) throws IOException {
            connect(target, 0);
        }

        @Override
        public void connect(SocketAddress target, int timeout) throws IOException {
            super.connect(new InetSocketAddress(proxyHost, proxyPort), timeout);
            try {
                setSoTimeout(timeout);
                openTunnel((InetSocketAddress) target);
                setSoTimeout(0);
            } catch (IOException e) {
                close();
                throw e;
            }
        }

        private void openTunnel(InetSocketAddress target) throws IOException {
            String host = target.getHostString();
            if (host.indexOf(':') >= 0 && !host.startsWith("[")) {
                host = "[" + host + "]";
            }
            String address = host + ":" + target.getPort();
            String request = "CONNECT " + address + " HTTP/1.1\r\n"
                    + "Host: " + address + "\r\n"
                    + "Proxy-Authorization: " + authorization + "\r\n\r\n";
            getOutputStream().write(request.getBytes(StandardCharsets.ISO_8859_1));
            getOutputStream().flush();
            String statusLine = readStatusLine(getInputStream());
            String[] parts = statusLine.split(" ", 3);
            if (parts.length < 2 || !parts[1].matches("2\\d\\d")) {
                throw new ConnectException("proxy " + proxyHost + ":" + proxyPort
                        + " refused a tunnel to " + address + ": " + statusLine);
            }
        }

        private String readStatusLine(InputStream in) throws IOException {
            StringBuilder response = new StringBuilder();
            while (response.indexOf("\r\n\r\n", response.length() - 4) < 0) {
                int c = in.read();
                if (c < 0 || response.length() == MAX_RESPONSE_LENGTH) {
                    throw new IOException("invalid response to CONNECT from proxy "
                            + proxyHost + ":" + proxyPort);
                }
                response.append((char) c);
            }
            return response.substring(0, response.indexOf("\r\n"));
        }
    }

    @Override
    public Socket createSocket() {
        return new TunnelSocket();
    }

    @Override
    public Socket createSocket(Socket socket, String host, int port, boolean autoClose) throws IOException {
        return tls.createSocket(socket, host, port, autoClose);
    }

    // HttpsURLConnection calls these after a failed tunnel, to connect without the proxy.
    @Override
    public Socket createSocket(String host, int port) throws IOException {
        throw directConnection();
    }

    @Override
    public Socket createSocket(String host, int port, InetAddress localHost, int localPort) throws IOException {
        throw directConnection();
    }

    @Override
    public Socket createSocket(InetAddress host, int port) throws IOException {
        throw directConnection();
    }

    @Override
    public Socket createSocket(InetAddress host, int port, InetAddress localHost, int localPort)
            throws IOException {
        throw directConnection();
    }

    private static IOException directConnection() {
        return new IOException("direct connection not allowed");
    }

    @Override
    public String[] getDefaultCipherSuites() {
        return tls.getDefaultCipherSuites();
    }

    @Override
    public String[] getSupportedCipherSuites() {
        return tls.getSupportedCipherSuites();
    }
}
