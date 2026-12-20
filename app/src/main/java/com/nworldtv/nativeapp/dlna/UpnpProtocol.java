package com.nworldtv.nativeapp.dlna;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class UpnpProtocol {
    public static final String SSDP_GROUP = "239.255.255.250";
    public static final int SSDP_PORT = 1900;
    public static final int HTTP_PORT = 49152;
    public static final String UUID = "uuid:b5134c8c-82c5-46f3-a972-dc14e31b1242";
    public static final String ROOT = "upnp:rootdevice";
    public static final String DEVICE = "urn:schemas-upnp-org:device:MediaRenderer:1";
    public static final String AV_TRANSPORT = "urn:schemas-upnp-org:service:AVTransport:1";
    public static final String RENDERING_CONTROL = "urn:schemas-upnp-org:service:RenderingControl:1";
    public static final String CONNECTION_MANAGER = "urn:schemas-upnp-org:service:ConnectionManager:1";
    public static final String SERVER_HEADER = "Android/9 UPnP/1.0 CarDlna/0.1";
    public static final String[] TYPES = {
            ROOT, UUID, DEVICE, AV_TRANSPORT, RENDERING_CONTROL, CONNECTION_MANAGER
    };

    private static final ConcurrentHashMap<String, Pattern> TAG_PATTERNS = new ConcurrentHashMap<>();
    private static final Pattern NUMERIC_ENTITY_PATTERN = Pattern.compile("&#(x?[0-9a-fA-F]+);");

    private UpnpProtocol() {
    }

    public static String usn(String type) {
        return UUID.equals(type) ? UUID : UUID + "::" + type;
    }

    public static String buildSsdpNotify(String host, int port, String type) {
        return "NOTIFY * HTTP/1.1\r\n"
                + "HOST: " + SSDP_GROUP + ":" + SSDP_PORT + "\r\n"
                + "CACHE-CONTROL: max-age=120\r\n"
                + "LOCATION: http://" + host + ":" + port + "/device.xml\r\n"
                + "NT: " + type + "\r\n"
                + "NTS: ssdp:alive\r\n"
                + "SERVER: " + SERVER_HEADER + "\r\n"
                + "USN: " + usn(type) + "\r\n\r\n";
    }

    public static String buildSsdpSearchResponse(String host, int port, String type) {
        return "HTTP/1.1 200 OK\r\n"
                + "CACHE-CONTROL: max-age=120\r\n"
                + "EXT:\r\n"
                + "LOCATION: http://" + host + ":" + port + "/device.xml\r\n"
                + "SERVER: " + SERVER_HEADER + "\r\n"
                + "ST: " + type + "\r\n"
                + "USN: " + usn(type) + "\r\n\r\n";
    }

    public static String buildDeviceXml(String friendlyName) {
        return "<?xml version=\"1.0\"?>"
                + "<root xmlns=\"urn:schemas-upnp-org:device-1-0\">"
                + "<specVersion><major>1</major><minor>0</minor></specVersion>"
                + "<device>"
                + "<deviceType>" + DEVICE + "</deviceType>"
                + "<friendlyName>" + escapeXml(friendlyName) + "</friendlyName>"
                + "<manufacturer>影世界</manufacturer>"
                + "<modelName>影世界视频接收端</modelName>"
                + "<UDN>" + UUID + "</UDN>"
                + "<serviceList>"
                + buildServiceXml("AVTransport", AV_TRANSPORT)
                + buildServiceXml("RenderingControl", RENDERING_CONTROL)
                + buildServiceXml("ConnectionManager", CONNECTION_MANAGER)
                + "</serviceList>"
                + "</device>"
                + "</root>";
    }

    private static String buildServiceXml(String id, String type) {
        return "<service>"
                + "<serviceType>" + type + "</serviceType>"
                + "<serviceId>urn:upnp-org:serviceId:" + id + "</serviceId>"
                + "<SCPDURL>/" + id + ".xml</SCPDURL>"
                + "<controlURL>/control/" + id + "</controlURL>"
                + "<eventSubURL>/event/" + id + "</eventSubURL>"
                + "</service>";
    }

    public static String buildScpdXml(String path) {
        boolean isAv = path != null && path.contains("AVTransport");
        boolean isRc = path != null && path.contains("RenderingControl");
        String[] actions;
        if (isAv) {
            actions = new String[]{
                    "SetAVTransportURI", "SetNextAVTransportURI",
                    "Play", "Pause", "Stop", "Seek", "Next", "Previous",
                    "GetTransportInfo", "GetPositionInfo", "GetMediaInfo",
                    "GetTransportSettings", "GetCurrentTransportActions"
            };
        } else if (isRc) {
            actions = new String[]{"GetVolume", "SetVolume", "GetMute", "SetMute"};
        } else {
            actions = new String[]{"GetProtocolInfo", "GetCurrentConnectionIDs", "GetCurrentConnectionInfo"};
        }

        StringBuilder xml = new StringBuilder();
        xml.append("<?xml version=\"1.0\"?>")
                .append("<scpd xmlns=\"urn:schemas-upnp-org:service-1-0\">")
                .append("<specVersion><major>1</major><minor>0</minor></specVersion>")
                .append("<actionList>");

        LinkedHashMap<String, String> states = new LinkedHashMap<>();
        for (String action : actions) {
            xml.append("<action><name>").append(action).append("</name><argumentList>");
            if (isAv) {
                appendAvTransportArguments(xml, states, action);
            } else if (isRc) {
                appendRenderingControlArguments(xml, states, action);
            } else {
                appendConnectionManagerArguments(xml, states, action);
            }
            xml.append("</argumentList></action>");
        }

        xml.append("</actionList><serviceStateTable>");
        for (Map.Entry<String, String> entry : states.entrySet()) {
            xml.append("<stateVariable sendEvents=\"no\">")
                    .append("<name>").append(entry.getKey()).append("</name>")
                    .append("<dataType>").append(entry.getValue()).append("</dataType>")
                    .append("</stateVariable>");
        }
        return xml.append("</serviceStateTable></scpd>").toString();
    }

    private static void appendAvTransportArguments(StringBuilder xml, Map<String, String> states, String action) {
        addArg(xml, states, "InstanceID", "in", "A_ARG_TYPE_InstanceID", "ui4");
        switch (action) {
            case "SetAVTransportURI":
                addArg(xml, states, "CurrentURI", "in", "AVTransportURI", "string");
                addArg(xml, states, "CurrentURIMetaData", "in", "AVTransportURIMetaData", "string");
                break;
            case "SetNextAVTransportURI":
                addArg(xml, states, "NextURI", "in", "NextAVTransportURI", "string");
                addArg(xml, states, "NextURIMetaData", "in", "NextAVTransportURIMetaData", "string");
                break;
            case "Play":
                addArg(xml, states, "Speed", "in", "TransportPlaySpeed", "string");
                break;
            case "Seek":
                addArg(xml, states, "Unit", "in", "A_ARG_TYPE_SeekMode", "string");
                addArg(xml, states, "Target", "in", "A_ARG_TYPE_SeekTarget", "string");
                break;
            case "GetTransportInfo":
                addArg(xml, states, "CurrentTransportState", "out", "TransportState", "string");
                addArg(xml, states, "CurrentTransportStatus", "out", "TransportStatus", "string");
                addArg(xml, states, "CurrentSpeed", "out", "TransportPlaySpeed", "string");
                break;
            case "GetPositionInfo":
                addArg(xml, states, "Track", "out", "CurrentTrack", "ui4");
                addArg(xml, states, "TrackDuration", "out", "CurrentTrackDuration", "string");
                addArg(xml, states, "TrackMetaData", "out", "CurrentTrackMetaData", "string");
                addArg(xml, states, "TrackURI", "out", "CurrentTrackURI", "string");
                addArg(xml, states, "RelTime", "out", "RelativeTimePosition", "string");
                addArg(xml, states, "AbsTime", "out", "AbsoluteTimePosition", "string");
                addArg(xml, states, "RelCount", "out", "RelativeCounterPosition", "i4");
                addArg(xml, states, "AbsCount", "out", "AbsoluteCounterPosition", "i4");
                break;
            case "GetMediaInfo":
                addArg(xml, states, "NrTracks", "out", "NumberOfTracks", "ui4");
                addArg(xml, states, "MediaDuration", "out", "CurrentMediaDuration", "string");
                addArg(xml, states, "CurrentURI", "out", "AVTransportURI", "string");
                addArg(xml, states, "CurrentURIMetaData", "out", "AVTransportURIMetaData", "string");
                addArg(xml, states, "NextURI", "out", "NextAVTransportURI", "string");
                addArg(xml, states, "NextURIMetaData", "out", "NextAVTransportURIMetaData", "string");
                addArg(xml, states, "PlayMedium", "out", "PlaybackStorageMedium", "string");
                addArg(xml, states, "RecordMedium", "out", "RecordStorageMedium", "string");
                addArg(xml, states, "WriteStatus", "out", "RecordMediumWriteStatus", "string");
                break;
            case "GetTransportSettings":
                addArg(xml, states, "PlayMode", "out", "CurrentPlayMode", "string");
                addArg(xml, states, "RecQualityMode", "out", "CurrentRecordQualityMode", "string");
                break;
            case "GetCurrentTransportActions":
                addArg(xml, states, "Actions", "out", "CurrentTransportActions", "string");
                break;
            default:
                break;
        }
    }

    private static void appendRenderingControlArguments(StringBuilder xml, Map<String, String> states, String action) {
        addArg(xml, states, "InstanceID", "in", "A_ARG_TYPE_InstanceID", "ui4");
        addArg(xml, states, "Channel", "in", "A_ARG_TYPE_Channel", "string");
        switch (action) {
            case "GetVolume":
                addArg(xml, states, "CurrentVolume", "out", "Volume", "ui2");
                break;
            case "SetVolume":
                addArg(xml, states, "DesiredVolume", "in", "Volume", "ui2");
                break;
            case "GetMute":
                addArg(xml, states, "CurrentMute", "out", "Mute", "boolean");
                break;
            case "SetMute":
                addArg(xml, states, "DesiredMute", "in", "Mute", "boolean");
                break;
            default:
                break;
        }
    }

    private static void appendConnectionManagerArguments(StringBuilder xml, Map<String, String> states, String action) {
        switch (action) {
            case "GetProtocolInfo":
                addArg(xml, states, "Source", "out", "SourceProtocolInfo", "string");
                addArg(xml, states, "Sink", "out", "SinkProtocolInfo", "string");
                break;
            case "GetCurrentConnectionIDs":
                addArg(xml, states, "ConnectionIDs", "out", "CurrentConnectionIDs", "string");
                break;
            case "GetCurrentConnectionInfo":
                addArg(xml, states, "ConnectionID", "in", "A_ARG_TYPE_ConnectionID", "i4");
                for (String name : new String[]{"RcsID", "AVTransportID", "PeerConnectionID"}) {
                    addArg(xml, states, name, "out", "A_ARG_TYPE_" + name, "i4");
                }
                for (String name : new String[]{"ProtocolInfo", "PeerConnectionManager", "Direction", "Status"}) {
                    addArg(xml, states, name, "out", "A_ARG_TYPE_" + name, "string");
                }
                break;
            default:
                break;
        }
    }

    private static void addArg(StringBuilder xml, Map<String, String> states,
                               String name, String direction, String state, String dataType) {
        states.put(state, dataType);
        xml.append("<argument>")
                .append("<name>").append(name).append("</name>")
                .append("<direction>").append(direction).append("</direction>")
                .append("<relatedStateVariable>").append(state).append("</relatedStateVariable>")
                .append("</argument>");
    }

    public static String buildSoapResponse(String serviceType, String action, String bodyXml) {
        String safeBody = bodyXml == null ? "" : bodyXml;
        return "<?xml version=\"1.0\" encoding=\"utf-8\"?>"
                + "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" "
                + "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">"
                + "<s:Body>"
                + "<u:" + action + "Response xmlns:u=\"" + serviceType + "\">"
                + safeBody
                + "</u:" + action + "Response>"
                + "</s:Body>"
                + "</s:Envelope>";
    }

    public static String buildSoapFault(String faultCode, String description) {
        return "<?xml version=\"1.0\" encoding=\"utf-8\"?>"
                + "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" "
                + "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">"
                + "<s:Body>"
                + "<s:Fault>"
                + "<faultcode>s:Client</faultcode>"
                + "<faultstring>UPnPError</faultstring>"
                + "<detail>"
                + "<UPnPError xmlns=\"urn:schemas-upnp-org:control-1-0\">"
                + "<errorCode>" + escapeXml(faultCode) + "</errorCode>"
                + "<errorDescription>" + escapeXml(description) + "</errorDescription>"
                + "</UPnPError>"
                + "</detail>"
                + "</s:Fault>"
                + "</s:Body>"
                + "</s:Envelope>";
    }

    public static String extractXmlTag(String xml, String tagName) {
        if (xml == null || tagName == null || tagName.isEmpty()) {
            return "";
        }
        Pattern pattern = TAG_PATTERNS.computeIfAbsent(tagName, name -> {
            String quoted = Pattern.quote(name);
            return Pattern.compile(
                    "<(?:[\\w.-]+:)?" + quoted + "(?:\\s[^>]*)?>(.*?)</(?:[\\w.-]+:)?" + quoted + ">",
                    Pattern.DOTALL | Pattern.CASE_INSENSITIVE
            );
        });
        Matcher matcher = pattern.matcher(xml);
        if (!matcher.find()) {
            return "";
        }
        String raw = matcher.group(1).trim();
        if (raw.startsWith("<![CDATA[") && raw.endsWith("]]>")) {
            return raw.substring(9, raw.length() - 3);
        }
        return unescapeXml(raw);
    }

    public static String escapeXml(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        return value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }

    public static String unescapeXml(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        String decoded = value;
        if (decoded.indexOf("&#") >= 0) {
            Matcher matcher = NUMERIC_ENTITY_PATTERN.matcher(decoded);
            StringBuffer sb = new StringBuffer();
            while (matcher.find()) {
                String token = matcher.group(1);
                try {
                    int codePoint = token.startsWith("x") || token.startsWith("X")
                            ? Integer.parseInt(token.substring(1), 16)
                            : Integer.parseInt(token, 10);
                    if (Character.isValidCodePoint(codePoint)) {
                        matcher.appendReplacement(sb, Matcher.quoteReplacement(new String(Character.toChars(codePoint))));
                    }
                } catch (NumberFormatException ignored) {
                    // Keep original entity if malformed.
                }
            }
            matcher.appendTail(sb);
            decoded = sb.toString();
        }
        return decoded
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
                .replace("&amp;", "&");
    }

    public static int parseTimeMs(String raw) {
        if (raw == null || raw.isEmpty()) {
            return 0;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || trimmed.startsWith("-")) {
            return 0;
        }
        try {
            String[] parts = trimmed.split(":");
            if (parts.length != 3) {
                return 0;
            }
            if (parts[0].startsWith("-") || parts[1].startsWith("-") || parts[2].startsWith("-")) {
                return 0;
            }
            int hours = Integer.parseInt(parts[0]);
            int minutes = Integer.parseInt(parts[1]);
            double seconds = Double.parseDouble(parts[2]);
            if (hours < 0 || minutes < 0 || seconds < 0 || Double.isNaN(seconds) || Double.isInfinite(seconds)) {
                return 0;
            }
            double totalMs = (hours * 3600.0 + minutes * 60.0 + seconds) * 1000.0;
            if (totalMs > Integer.MAX_VALUE) {
                return Integer.MAX_VALUE;
            }
            return (int) Math.round(totalMs);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public static String formatTimeMs(int ms) {
        int seconds = Math.max(0, ms) / 1000;
        return String.format(Locale.US, "%02d:%02d:%02d",
                seconds / 3600, (seconds / 60) % 60, seconds % 60);
    }

    public static String parseHttpHeader(String headers, String name) {
        if (headers == null || name == null) {
            return null;
        }
        for (String line : headers.split("\r?\n")) {
            int colon = line.indexOf(':');
            if (colon > 0 && line.substring(0, colon).trim().equalsIgnoreCase(name)) {
                return line.substring(colon + 1).trim();
            }
        }
        return null;
    }

    public static String httpReasonPhrase(int statusCode) {
        switch (statusCode) {
            case 200:
                return "OK";
            case 400:
                return "Bad Request";
            case 404:
                return "Not Found";
            case 413:
                return "Payload Too Large";
            case 500:
                return "Internal Server Error";
            case 503:
                return "Service Unavailable";
            default:
                return "Error";
        }
    }
}
