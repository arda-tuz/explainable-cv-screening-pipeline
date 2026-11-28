package tr.edu.etu.singleton.ecsp.e2e.support;

import com.microsoft.playwright.APIRequest;
import com.microsoft.playwright.Playwright;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.TypeExcludeFilter;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.type.classreading.MetadataReader;
import org.springframework.core.type.classreading.MetadataReaderFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import tr.edu.etu.singleton.ecsp.EcspApplication;

/**
 * DEC-TEST-12: an application started inside a test method (profile {@code test}, random port, its own in-memory H2
 * name, the given WireMock base URL), for scenarios that need two lifetimes over one database. Not pattern code.
 */
public final class StandaloneApp implements AutoCloseable {
  /** Same token as the default context (17.1.7). */
  static final String TOKEN = "test-token-0123456789abcdef0123456789abcdef";

  private static final Pattern H2_NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_-]{0,62}");

  private final ConfigurableApplicationContext context;
  private final String jdbcUrl;
  private final String jdbcUser;
  private final String jdbcPassword;
  private final String baseUrl;

  private StandaloneApp(ConfigurableApplicationContext context, String jdbcUrl) {
    this.context = context;
    this.jdbcUrl = jdbcUrl;
    // the application's own credentials (17.1.4), kept so that db() works after close()/kill()
    this.jdbcUser = context.getEnvironment().getProperty("spring.datasource.username", "");
    this.jdbcPassword = context.getEnvironment().getProperty("spring.datasource.password", "");
    this.baseUrl =
        "http://localhost:" + context.getEnvironment().getRequiredProperty("local.server.port");
  }

  /** Starts the application; {@code extraProps} are added last and win. */
  public static StandaloneApp start(
      String h2Name, String wireMockBaseUrl, Map<String, String> extraProps) {
    if (!H2_NAME.matcher(h2Name).matches())
      throw new IllegalArgumentException("not an H2 database name: " + h2Name);
    String url = "jdbc:h2:mem:" + h2Name + ";DB_CLOSE_DELAY=-1";
    Map<String, Object> props = new LinkedHashMap<>();
    props.put("server.port", "0");
    props.put("spring.datasource.url", url);
    props.put("ecsp.llm.anthropic.base-url", Objects.requireNonNull(wireMockBaseUrl));
    props.putAll(extraProps);
    String[] args =
        props.entrySet().stream()
            .map(e -> "--" + e.getKey() + "=" + e.getValue())
            .toArray(String[]::new);
    ConfigurableApplicationContext ctx =
        new SpringApplicationBuilder(EcspApplication.class)
            .profiles("test")
            .initializers(
                c ->
                    c.getBeanFactory()
                        .registerSingleton("ecspNoTestConfigurations", new NoTestConfigurations()))
            .run(args);
    return new StandaloneApp(ctx, url);
  }

  public String baseUrl() {
    return baseUrl;
  }

  /** A REST helper for this application with the access token preset; the caller disposes it. */
  public EcspApi api(Playwright playwright) {
    return new EcspApi(
        playwright
            .request()
            .newContext(
                new APIRequest.NewContextOptions()
                    .setBaseURL(baseUrl)
                    .setExtraHTTPHeaders(Map.of("Authorization", "Bearer " + TOKEN))));
  }

  /** A {@link TestDb} over a plain JDBC data source on the same H2 URL; usable after {@link #close()}/{@link #kill()}. */
  public TestDb db() {
    SimpleDriverDataSource ds = new SimpleDriverDataSource();
    ds.setDriverClass(org.h2.Driver.class);
    ds.setUrl(jdbcUrl);
    ds.setUsername(jdbcUser);
    ds.setPassword(jdbcPassword);
    return new TestDb(JdbcClient.create(ds));
  }

  /** Graceful stop through {@link SpringApplication#exit}. */
  @Override
  public void close() {
    if (context.isActive()) SpringApplication.exit(context);
  }

  /**
   * No grace (AC-13-16): {@code EcspAssembly.closeNow()} interrupts the running job item, then the context is closed;
   * {@link SpringApplication#exit} is skipped. {@code EcspAssembly} is reached by its simple name because it comes with
   * the composition root (MU4-INTEG); until then every executor bean is stopped with {@code shutdownNow()}.
   */
  public void kill() {
    if (!context.isActive()) return;
    // close the pool first: the old worker must not commit its interrupt handling, so the database
    // keeps the crash state of E2E-67 (the in-memory H2 lives on through DB_CLOSE_DELAY=-1)
    context
        .getBeansOfType(javax.sql.DataSource.class)
        .values()
        .forEach(
            ds -> {
              if (ds instanceof AutoCloseable c) {
                try {
                  c.close();
                } catch (Exception e) {
                  throw new IllegalStateException("connection pool not closable", e);
                }
              }
            });
    boolean assembly = false;
    for (Object bean : context.getBeansOfType(AutoCloseable.class).values())
      if (bean.getClass().getSimpleName().equals("EcspAssembly")) {
        try {
          bean.getClass().getMethod("closeNow").invoke(bean);
          assembly = true;
        } catch (ReflectiveOperationException e) {
          throw new IllegalStateException("EcspAssembly.closeNow() not callable", e);
        }
      }
    if (!assembly)
      context
          .getBeansOfType(java.util.concurrent.ExecutorService.class)
          .values()
          .forEach(java.util.concurrent.ExecutorService::shutdownNow);
    context.close();
  }

  /**
   * Excludes every {@code @TestConfiguration} from the root-package component scan of an application started outside
   * the TestContext framework (CT-2). {@code equals} and {@code hashCode} are overridden because Boot's {@code
   * TypeExcludeFilter} throws from the inherited ones.
   */
  public static class NoTestConfigurations extends TypeExcludeFilter {
    @Override
    public boolean match(MetadataReader r, MetadataReaderFactory f) throws IOException {
      return r.getAnnotationMetadata().hasAnnotation(TestConfiguration.class.getName());
    }

    @Override
    public boolean equals(Object o) {
      return o != null && o.getClass() == getClass();
    }

    @Override
    public int hashCode() {
      return getClass().hashCode();
    }
  }
}
