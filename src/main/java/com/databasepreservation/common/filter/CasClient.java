/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE file at the root of the source
 * tree and available online at
 *
 * https://github.com/keeps/dbptk-ui
 */
package com.databasepreservation.common.filter;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.roda.core.data.exceptions.AuthenticationDeniedException;
import org.roda.core.data.exceptions.GenericException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * CAS client.
 * 
 * Adapted from https://wiki.jasig.org/display/casum/restful+api.
 * 
 * @author Rui Castro <rui.castro@gmail.com>
 */
public class CasClient {
  /** Logger. */
  private static final Logger LOGGER = LoggerFactory.getLogger(CasClient.class);
  /** No ticket message. */
  private static final String NO_TICKET = "Successful ticket granting request, but no ticket found!";
  /** CAS server URL. */
  private final String casServerUrlPrefix;
  /** HTTP client. */
  private final HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
    .connectTimeout(Duration.ofSeconds(10)).build();

  /**
   * Constructor.
   *
   * @param casServerUrlPrefix
   *          CAS server URL.
   */
  public CasClient(final String casServerUrlPrefix) {
    this.casServerUrlPrefix = casServerUrlPrefix;
  }

  /**
   * Get a <strong>Ticket Granting Ticket</strong> from the CAS server for the
   * specified <i>username</i> and <i>password</i>.
   *
   * @param username
   *          the username.
   * @param password
   *          the password.
   * @return the <strong>Ticket Granting Ticket</strong>
   * @throws AuthenticationDeniedException
   *           if the CAS server rejected the specified credentials.
   * @throws GenericException
   *           if some error occurred.
   */
  public String getTicketGrantingTicket(final String username, final String password)
    throws AuthenticationDeniedException, GenericException {
    final HttpResponse<String> response = post(String.format("%s/v1/tickets", this.casServerUrlPrefix),
      String.format("username=%s&password=%s", encode(username), encode(password)));
    if (response.statusCode() == 201) {
      final Matcher matcher = Pattern.compile(".*action=\".*/(.*?)\".*").matcher(response.body());
      if (matcher.matches()) {
        return matcher.group(1);
      }
      LOGGER.warn(NO_TICKET);
      throw new GenericException(NO_TICKET);
    } else if (response.statusCode() == 401) {
      throw new AuthenticationDeniedException("Could not create ticket: " + response.statusCode());
    } else {
      throw invalidResponse(response);
    }
  }

  /**
   * Get a <strong>Service Ticket</strong> from the CAS server for the specified
   * <strong>Ticket Granting Ticket</strong> and <strong>service</strong>.
   *
   * @param ticketGrantingTicket
   *          the <strong>Ticket Granting Ticket</strong>.
   * @param service
   *          the service URL.
   * @return the <strong>Service Ticket</strong>.
   * @throws GenericException
   *           if some error occurred.
   */
  public String getServiceTicket(final String ticketGrantingTicket, final String service) throws GenericException {
    final HttpResponse<String> response = post(
      String.format("%s/v1/tickets/%s", casServerUrlPrefix, ticketGrantingTicket), "service=" + encode(service));
    if (response.statusCode() == 200) {
      return response.body();
    }
    throw invalidResponse(response);
  }

  private HttpResponse<String> post(final String url, final String form) throws GenericException {
    try {
      final HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30))
        .header("Content-Type", "application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString(form))
        .build();
      return client.send(request, HttpResponse.BodyHandlers.ofString());
    } catch (final IllegalArgumentException e) {
      // no message or cause: both would carry the URL, which contains the ticket
      throw new GenericException("Invalid CAS server request URL");
    } catch (final IOException e) {
      throw new GenericException(e.getMessage(), e);
    } catch (final InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new GenericException("Interrupted while contacting the CAS server", e);
    }
  }

  private static String encode(final String value) {
    // ISO-8859-1 is what commons-httpclient 3.1 used for forms, so logins keep behaving the same
    return URLEncoder.encode(value, StandardCharsets.ISO_8859_1);
  }

  private static GenericException invalidResponse(final HttpResponse<?> response) {
    final String message = "Invalid response from CAS server: " + response.statusCode();
    LOGGER.warn(message);
    return new GenericException(message);
  }

}
