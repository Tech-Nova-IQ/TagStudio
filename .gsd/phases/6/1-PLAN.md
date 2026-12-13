---
phase: 6
plan: 1
wave: 1
depends_on: []
files_modified:
  - src/test/resources/application.properties
  - src/test/java/com/technova/tagstudio/AuthAndAdminIntegrationTest.java
  - src/main/resources/application.properties
  - src/main/java/com/technova/tagstudio/security/DataInitializer.java
  - src/main/java/com/technova/tagstudio/exception/GlobalExceptionHandler.java
  - src/main/java/com/technova/tagstudio/service/EmailService.java
  - src/main/java/com/technova/tagstudio/service/ChatService.java
  - src/main/resources/static/js/app.js
  - src/test/java/com/technova/tagstudio/CriticalRemediationTest.java
autonomous: true
user_setup: []

must_haves:
  truths:
    - "C7: Integration tests run exclusively against an isolated in-memory H2 database and cannot modify ./data/tagstudio"
    - "C6: No hardcoded default administrator password exists in application.properties or DataInitializer; admin bootstrap is disabled by default and requires an explicit strong password when enabled"
    - "C5: GlobalExceptionHandler does not swallow Spring Security AccessDeniedException or AuthenticationException; method-level @PreAuthorize denials produce 403/Access Denied and unauthenticated requests redirect to login"
    - "C4: Plaintext email verification tokens are never logged in production; link logging requires an explicit dev-only setting (app.mail.log-verification-link=true)"
    - "C3: Gemini model is environment-configurable via GEMINI_MODEL and defaults to valid model gemini-2.5-flash"
    - "C2: Studio AI chat renders untrusted replies using safe DOM textContent with preserved line breaks and zero HTML/script execution"
    - "C1: Prompt tab renders generated results without ReferenceError: cleanTopic is not defined"
    - "Protected File Rule: src/main/java/com/technova/tagstudio/service/TagGeneratorService.java remains 100% untouched"
---

# Plan 6.1: Critical Code Review Remediation (C1–C7)

<objective>
Remediate all seven Critical findings (C1–C7) identified in `code_review_report.md` with minimal, targeted changes, strict adherence to the frozen `TagGeneratorService.java` rule, and empirical verification against an isolated test database.
</objective>

<execution_order>
Tasks are ordered by dependency and security risk:
1. C7 (Test DB Isolation) — MUST run first so no test execution ever touches `./data/tagstudio`.
2. C6 (Admin Bootstrap Secret Hardening) — Eliminates publicly known super-admin credentials.
3. C5 (GlobalExceptionHandler Security Fix) — Restores Spring Security exception propagation for `@PreAuthorize`.
4. C4 (Verification Token Log Redaction) — Prevents credential/token leakage to application logs.
5. C3 (Gemini Model Configuration) — Fixes invalid hardcoded `gemini-3.8-flash` model ID.
6. C2 (Studio AI Chat DOM XSS) — Eliminates arbitrary JS execution from LLM replies.
7. C1 (Prompt Tab `cleanTopic` ReferenceError) — Restores broken Prompt tab rendering.
</execution_order>

<tasks>

<task id="C7" type="auto">
  <name>C7: Isolate AuthAndAdminIntegrationTest from persistent H2 database</name>
  <files>
    src/test/resources/application.properties
    src/test/java/com/technova/tagstudio/AuthAndAdminIntegrationTest.java
  </files>
  <action>
    Create `src/test/resources/application.properties` configuring an isolated in-memory H2 database (`jdbc:h2:mem:tagstudio-test;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE`), `create-drop` DDL, explicit test-only admin bootstrap credentials, `app.mail.log-verification-link=false`, and empty `gemini.api.key`.
    In `AuthAndAdminIntegrationTest.java`, remove misleading `@Transactional` from `@BeforeEach setup()`, clean `auditLogRepository` safely without touching persistent files, read the test bootstrap password from `@Value("${app.bootstrap.admin.password}")`, and add a test asserting the active datasource URL is `jdbc:h2:mem:` (never `jdbc:h2:file:`).
  </action>
  <verify>Run `AuthAndAdminIntegrationTest` and verify datasource URL assertion passes and `./data/tagstudio` is untouched.</verify>
  <done>All tests run solely against an isolated in-memory H2 database with deterministic cleanup.</done>
</task>

<task id="C6" type="auto">
  <name>C6: Remove hardcoded admin password fallback and secure bootstrap defaults</name>
  <files>
    src/main/resources/application.properties
    src/main/java/com/technova/tagstudio/security/DataInitializer.java
    src/test/java/com/technova/tagstudio/CriticalRemediationTest.java
  </files>
  <action>
    In `src/main/resources/application.properties`, default `app.bootstrap.admin.enabled=${BOOTSTRAP_ADMIN_ENABLED:false}` and `app.bootstrap.admin.password=${ADMIN_PASSWORD:}` (no hardcoded fallback).
    In `DataInitializer.java`, default `bootstrapEnabled` to `false` and `adminPassword` to empty string. When `bootstrapEnabled` is `true` and no admin exists, validate that `adminPassword` is non-blank and satisfies strong password complexity (minimum 12 characters or strong policy: >= 8 chars with uppercase, lowercase, digit, and special character) before provisioning, throwing `IllegalStateException` without logging the password if invalid.
    Add focused unit tests in `CriticalRemediationTest.java` verifying: disabled by default, fail-fast on missing/weak password, and successful bootstrap with strong password.
  </action>
  <verify>Run `CriticalRemediationTest` and `AuthAndAdminIntegrationTest`.</verify>
  <done>No publicly known default admin password exists; bootstrap is off by default and fails fast without an explicit strong password.</done>
</task>

<task id="C5" type="auto">
  <name>C5: Fix GlobalExceptionHandler to propagate Spring Security exceptions</name>
  <files>
    src/main/java/com/technova/tagstudio/exception/GlobalExceptionHandler.java
    src/test/java/com/technova/tagstudio/CriticalRemediationTest.java
  </files>
  <action>
    In `GlobalExceptionHandler.java`, add explicit `@ExceptionHandler` methods for `AccessDeniedException` and `AuthenticationException` that re-throw them so Spring Security's `ExceptionTranslationFilter` and `CustomAccessDeniedHandler` handle method-level `@PreAuthorize` denials and unauthenticated access properly instead of returning HTTP 500 JSON.
    Add a MockMvc test in `CriticalRemediationTest.java` exercising a `@PreAuthorize("hasAuthority('ROLE_ADMIN')")` endpoint outside `/admin/**` to verify `ROLE_USER` receives 302 `/access-denied` (not 500 JSON), unauthenticated users redirect to `/login`, and `ROLE_ADMIN` gets 200 OK.
  </action>
  <verify>Run `CriticalRemediationTest` MockMvc security tests.</verify>
  <done>Spring Security authorization and authentication exceptions propagate cleanly to Spring Security handlers.</done>
</task>

<task id="C4" type="auto">
  <name>C4: Prevent plaintext email verification tokens from appearing in application logs</name>
  <files>
    src/main/resources/application.properties
    src/main/java/com/technova/tagstudio/service/EmailService.java
    src/test/java/com/technova/tagstudio/CriticalRemediationTest.java
  </files>
  <action>
    Add `app.mail.log-verification-link=${MAIL_LOG_VERIFICATION_LINK:false}` to `application.properties`.
    In `EmailService.java`, inject `@Value("${app.mail.log-verification-link:false}") private boolean logVerificationLink;`.
    Remove unconditional logging of `verificationUrl` from both `INFO` preparation log (line 39) and `ERROR` SMTP fallback log (lines 58-59). Only log the verification link when `logVerificationLink` is explicitly `true` (dev-only).
    Add focused tests with Spring Boot `OutputCaptureExtension` confirming zero token leakage by default (including on SMTP error) and opt-in logging when enabled.
  </action>
  <verify>Run `CriticalRemediationTest` email log capture tests.</verify>
  <done>Plaintext verification tokens never appear in application logs unless dev-only flag is explicitly enabled.</done>
</task>

<task id="C3" type="auto">
  <name>C3: Make Gemini model environment-configurable with valid default gemini-2.5-flash</name>
  <files>
    src/main/resources/application.properties
    src/main/java/com/technova/tagstudio/service/ChatService.java
    src/test/java/com/technova/tagstudio/CriticalRemediationTest.java
  </files>
  <action>
    Update `src/main/resources/application.properties` line 51 to `gemini.model=${GEMINI_MODEL:gemini-2.5-flash}`.
    Update `ChatService.java` `@Value` default to `@Value("${gemini.model:gemini-2.5-flash}")`.
    Add focused test verifying `ChatService.buildRequestBody(...)` uses `gemini-2.5-flash` by default and honors `gemini.model` property overrides.
  </action>
  <verify>Run `CriticalRemediationTest` and `ChatServiceTest`.</verify>
  <done>Gemini model is configurable via `GEMINI_MODEL` and defaults to valid `gemini-2.5-flash`.</done>
</task>

<task id="C2" type="auto">
  <name>C2: Fix DOM XSS in Studio AI chat rendering</name>
  <files>
    src/main/resources/static/js/app.js
    src/test/java/com/technova/tagstudio/CriticalRemediationTest.java
  </files>
  <action>
    In `src/main/resources/static/js/app.js`, replace `botMsgDiv.innerHTML = ...` (line 1540) with safe DOM creation (`document.createElement` + `textContent`) for the header, copy button, and reply body, applying `white-space: pre-wrap` on the reply body to preserve multi-line formatting cleanly without injecting HTML. Also ensure `appendChatMsg` never writes untrusted content to `innerHTML`.
    Preserve exact CSS classes, layout, and copy button functionality.
    Add an automated verification test checking `app.js` chat rendering uses safe `textContent` and never interpolates `data.reply` into `innerHTML`.
  </action>
  <verify>Inspect diff, run `CriticalRemediationTest`, and verify safe DOM rendering.</verify>
  <done>Studio AI chat renders untrusted replies safely via `textContent` with preserved line breaks and zero HTML/script execution.</done>
</task>

<task id="C1" type="auto">
  <name>C1: Fix cleanTopic ReferenceError in Prompt tab rendering</name>
  <files>
    src/main/resources/static/js/app.js
    src/test/java/com/technova/tagstudio/CriticalRemediationTest.java
  </files>
  <action>
    In `src/main/resources/static/js/app.js`, pass `entry.topic` from `renderPromptHistory()` (line 526) into `renderPromptContent(entry.data, contentContainer, entry.id, entry.topic)`, update `renderPromptContent(data, container, entryId, topic)` (line 533), and define `const cleanTopic = topic || cleanTopicString(data.videoTopic || '');` before line 564 so `optimizeDescriptionTemplate(...)` receives a defined topic string.
    Add an automated verification test validating `renderPromptContent` defines `cleanTopic` and `renderPromptHistory` passes `entry.topic`.
  </action>
  <verify>Inspect diff, run `CriticalRemediationTest`, and verify Prompt tab JS logic has no undefined `cleanTopic`.</verify>
  <done>Prompt tab generation renders cleanly without `ReferenceError: cleanTopic is not defined`.</done>
</task>

</tasks>
