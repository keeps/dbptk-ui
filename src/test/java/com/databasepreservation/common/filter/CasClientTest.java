/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE file at the root of the source
 * tree and available online at
 *
 * https://github.com/keeps/dbptk-ui
 */
package com.databasepreservation.common.filter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.roda.core.data.exceptions.AuthenticationDeniedException;
import org.roda.core.data.exceptions.GenericException;

import com.sun.net.httpserver.HttpServer;

public class CasClientTest {
  private HttpServer server;
  private CasClient client;
  private int status;
  private String responseBody = "";
  private String requestPath;
  private String requestBody;
  private String contentType;

  @BeforeEach
  public void startServer() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/", exchange -> {
      requestPath = exchange.getRequestURI().getPath();
      requestBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.US_ASCII);
      contentType = exchange.getRequestHeaders().getFirst("Content-Type");
      byte[] body = responseBody.getBytes(StandardCharsets.UTF_8);
      exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
      exchange.getResponseBody().write(body);
      exchange.close();
    });
    server.start();
    client = new CasClient("http://localhost:" + server.getAddress().getPort() + "/cas");
  }

  @AfterEach
  public void stopServer() {
    server.stop(0);
  }

  @Test
  public void createdReturnsTicketAndSendsEncodedForm() throws Exception {
    status = 201;
    responseBody = "<form action=\"http://localhost/cas/v1/tickets/TGT-1-abc\" method=\"POST\">";

    assertEquals("TGT-1-abc", client.getTicketGrantingTicket("user", "p\u00e9&a=b"));
    assertEquals("/cas/v1/tickets", requestPath);
    assertEquals("username=user&password=p%E9%26a%3Db", requestBody);
    assertEquals("application/x-www-form-urlencoded", contentType);
  }

  @Test
  public void unauthorizedIsAuthenticationDenied() {
    status = 401;
    assertThrows(AuthenticationDeniedException.class, () -> client.getTicketGrantingTicket("user", "wrong"));
  }

  @Test
  public void otherStatusIsGenericError() {
    status = 500;
    GenericException e = assertThrows(GenericException.class, () -> client.getTicketGrantingTicket("user", "pass"));
    assertEquals("Invalid response from CAS server: 500", e.getMessage());
  }

  @Test
  public void okReturnsServiceTicket() throws Exception {
    status = 200;
    responseBody = "ST-1-abc";

    assertEquals("ST-1-abc", client.getServiceTicket("TGT-1-abc", "http://app/api?a=b"));
    assertEquals("/cas/v1/tickets/TGT-1-abc", requestPath);
    assertEquals("service=http%3A%2F%2Fapp%2Fapi%3Fa%3Db", requestBody);
  }

  @Test
  public void malformedTicketIsGenericErrorWithoutLeakingIt() {
    GenericException e = assertThrows(GenericException.class,
      () -> client.getServiceTicket("TGT secret", "http://app"));
    assertFalse(e.getMessage().contains("secret"));
  }
}
