package com.nworldtv.nativeapp.dlna;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class UpnpProtocolTest {
    @Test
    public void escapeAndUnescapeXml_handlesNullAndEntities() {
        assertEquals("", UpnpProtocol.escapeXml(null));
        assertEquals("", UpnpProtocol.unescapeXml(null));
        assertEquals("&lt;a attr=&quot;x&quot; b=&apos;y&apos;&gt;&amp;",
                UpnpProtocol.escapeXml("<a attr=\"x\" b='y'>&"));
        assertEquals("<a attr=\"x\" b='y'>&",
                UpnpProtocol.unescapeXml("&lt;a attr=&quot;x&quot; b=&apos;y&apos;&gt;&amp;"));
        assertEquals("A&B", UpnpProtocol.unescapeXml("&#65;&#x26;B"));
        assertEquals("&lt;", UpnpProtocol.unescapeXml("&amp;lt;"));
    }

    @Test
    public void extractXmlTag_supportsNamespacesAttributesMultilineAndCdata() {
        String xml = "<s:Envelope><s:Body><u:SetAVTransportURI>"
                + "<ns:CurrentURI type=\"video\">http://example.com/v?a=1&amp;b=2</ns:CurrentURI>"
                + "<CurrentURIMetaData><![CDATA[<DIDL-Lite>&raw</DIDL-Lite>]]></CurrentURIMetaData>"
                + "</u:SetAVTransportURI></s:Body></s:Envelope>";
        assertEquals("http://example.com/v?a=1&b=2", UpnpProtocol.extractXmlTag(xml, "CurrentURI"));
        assertEquals("<DIDL-Lite>&raw</DIDL-Lite>", UpnpProtocol.extractXmlTag(xml, "CurrentURIMetaData"));
        assertEquals("", UpnpProtocol.extractXmlTag(xml, "Missing"));
        assertEquals("", UpnpProtocol.extractXmlTag(null, "CurrentURI"));
    }

    @Test
    public void parseAndFormatTimeMs_clampsInvalidAndNegativeValues() {
        assertEquals(0, UpnpProtocol.parseTimeMs(null));
        assertEquals(0, UpnpProtocol.parseTimeMs(""));
        assertEquals(0, UpnpProtocol.parseTimeMs("bad"));
        assertEquals(0, UpnpProtocol.parseTimeMs("-00:01:00"));
        assertEquals(3_723_500, UpnpProtocol.parseTimeMs("01:02:03.5"));
        assertEquals("00:00:00", UpnpProtocol.formatTimeMs(-5000));
        assertEquals("01:02:03", UpnpProtocol.formatTimeMs(3_723_000));
    }

    @Test
    public void parseHttpHeader_isCaseInsensitive() {
        String headers = "POST /control/AVTransport HTTP/1.1\r\n"
                + "Host: 192.168.15.1:49152\r\n"
                + "soapaction: \"urn:schemas-upnp-org:service:AVTransport:1#Play\"\r\n\r\n";
        assertEquals("\"urn:schemas-upnp-org:service:AVTransport:1#Play\"",
                UpnpProtocol.parseHttpHeader(headers, "SOAPACTION"));
        assertNull(UpnpProtocol.parseHttpHeader(headers, "X-Missing"));
    }

    @Test
    public void httpReasonPhrase_mapsStandardCodes() {
        assertEquals("OK", UpnpProtocol.httpReasonPhrase(200));
        assertEquals("Bad Request", UpnpProtocol.httpReasonPhrase(400));
        assertEquals("Not Found", UpnpProtocol.httpReasonPhrase(404));
        assertEquals("Payload Too Large", UpnpProtocol.httpReasonPhrase(413));
        assertEquals("Internal Server Error", UpnpProtocol.httpReasonPhrase(500));
        assertEquals("Service Unavailable", UpnpProtocol.httpReasonPhrase(503));
    }

    @Test
    public void buildersProduceExpectedUpnpPayloads() {
        String notify = UpnpProtocol.buildSsdpNotify("192.168.15.1", 49152, UpnpProtocol.AV_TRANSPORT);
        assertTrue(notify.startsWith("NOTIFY * HTTP/1.1\r\n"));
        assertTrue(notify.contains("LOCATION: http://192.168.15.1:49152/device.xml\r\n"));
        assertTrue(notify.contains("USN: " + UpnpProtocol.UUID + "::" + UpnpProtocol.AV_TRANSPORT + "\r\n"));

        String deviceXml = UpnpProtocol.buildDeviceXml("A & B");
        assertTrue(deviceXml.contains("<friendlyName>A &amp; B</friendlyName>"));
        assertTrue(deviceXml.contains("<UDN>" + UpnpProtocol.UUID + "</UDN>"));

        String avScpd = UpnpProtocol.buildScpdXml("/AVTransport.xml");
        assertTrue(avScpd.contains("<name>SetAVTransportURI</name>"));
        assertTrue(avScpd.contains("<name>SetNextAVTransportURI</name>"));

        String response = UpnpProtocol.buildSoapResponse(UpnpProtocol.AV_TRANSPORT, "Play", "<Ok>1</Ok>");
        assertTrue(response.contains("<u:PlayResponse xmlns:u=\"" + UpnpProtocol.AV_TRANSPORT + "\"><Ok>1</Ok></u:PlayResponse>"));

        String fault = UpnpProtocol.buildSoapFault("401", "Invalid Action");
        assertTrue(fault.contains("<errorCode>401</errorCode>"));
        assertTrue(fault.contains("<errorDescription>Invalid Action</errorDescription>"));
    }
}
