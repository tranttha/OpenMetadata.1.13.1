package org.openmetadata.service.security.auth;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.lang.reflect.Field;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.openmetadata.schema.email.SmtpSettings;
import org.openmetadata.schema.entity.teams.User;
import org.openmetadata.service.jdbi3.TokenRepository;
import org.openmetadata.service.util.email.EmailUtil;
import org.slf4j.LoggerFactory;

class BasicAuthenticatorTokenLoggingTest {
  private static final String BASE_URL = "https://om.example.test";
  private static final Pattern TOKEN_QUERY_PARAM = Pattern.compile("token=([0-9a-f-]{36})");

  private BasicAuthenticator authenticator;
  private ListAppender<ILoggingEvent> logAppender;
  private Logger authenticatorLogger;
  private MockedStatic<EmailUtil> emailUtil;
  private User user;

  @BeforeEach
  void setUp() throws ReflectiveOperationException {
    authenticator = new BasicAuthenticator();
    Field tokenRepositoryField = BasicAuthenticator.class.getDeclaredField("tokenRepository");
    tokenRepositoryField.setAccessible(true);
    tokenRepositoryField.set(authenticator, mock(TokenRepository.class));

    authenticatorLogger = (Logger) LoggerFactory.getLogger(BasicAuthenticator.class);
    authenticatorLogger.setLevel(Level.INFO);
    logAppender = new ListAppender<>();
    logAppender.start();
    authenticatorLogger.addAppender(logAppender);

    emailUtil = mockStatic(EmailUtil.class);
    emailUtil.when(EmailUtil::getOMBaseURL).thenReturn(BASE_URL);
    emailUtil
        .when(EmailUtil::getSmtpSettings)
        .thenReturn(new SmtpSettings().withEnableSmtpServer(true));

    user = new User().withId(UUID.randomUUID()).withName("victim").withFullyQualifiedName("victim");
  }

  @AfterEach
  void tearDown() {
    authenticatorLogger.detachAppender(logAppender);
    emailUtil.close();
  }

  @Test
  void sendPasswordResetLinkDoesNotLogResetToken() throws Exception {
    authenticator.sendPasswordResetLink(null, user, "subject", "template");

    ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
    emailUtil.verify(() -> EmailUtil.sendPasswordResetLink(link.capture(), any(), any(), any()));

    assertNoTokenInLogs(extractToken(link.getValue()));
    assertLogMentionsUserId();
  }

  @Test
  void sendEmailVerificationDoesNotLogVerificationToken() throws Exception {
    authenticator.sendEmailVerification(null, user);

    ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
    emailUtil.verify(() -> EmailUtil.sendEmailVerification(link.capture(), any()));

    assertNoTokenInLogs(extractToken(link.getValue()));
    assertLogMentionsUserId();
  }

  private String extractToken(String link) {
    Matcher matcher = TOKEN_QUERY_PARAM.matcher(link);
    assertTrue(matcher.find(), "link must carry the token");
    return matcher.group(1);
  }

  private void assertNoTokenInLogs(String token) {
    assertFalse(
        loggedMessages().stream().anyMatch(message -> message.contains(token)),
        "token must never appear in log output");
  }

  private void assertLogMentionsUserId() {
    String userId = user.getId().toString();
    assertTrue(loggedMessages().stream().anyMatch(message -> message.contains(userId)));
  }

  private List<String> loggedMessages() {
    return logAppender.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
  }
}
