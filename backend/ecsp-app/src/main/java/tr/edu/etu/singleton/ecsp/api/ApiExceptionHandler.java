package tr.edu.etu.singleton.ecsp.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import tr.edu.etu.singleton.ecsp.application.JobRefusedException;
import tr.edu.etu.singleton.ecsp.application.RuleViolationException;
import tr.edu.etu.singleton.ecsp.history.MissingSnapshotException;
import tr.edu.etu.singleton.ecsp.lifecycle.LifecycleViolationException;
import tr.edu.etu.singleton.ecsp.port.ConcurrentUpdateException;
import tr.edu.etu.singleton.ecsp.port.NotFoundException;
import tr.edu.etu.singleton.ecsp.sandbox.SandboxRefusedException;
import tr.edu.etu.singleton.ecsp.scoring.UnknownStrategyException;
import tr.edu.etu.singleton.ecsp.spec.Violation;

/** RFC 9457 problem documents for every /api error (15.3.1, 15.3.2). Not pattern code; maps types to statuses, codes to texts. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE) // before Boot's ProblemDetailsExceptionHandler
// (spring.mvc.problemdetails.enabled, 17.1.4)
public final class ApiExceptionHandler {

  private static final System.Logger LOG = System.getLogger(ApiExceptionHandler.class.getName());
  private static final Pattern ERROR_CODE =
      Pattern.compile("ERR-[A-Z0-9]+(-[A-Z0-9]+)*"); // = kernel.Invariants.ERROR_CODE
  private static final String STRATEGY_ROOT = "strategyConfig.";

  private final ErrorTexts texts;

  public ApiExceptionHandler(ErrorTexts texts) {
    this.texts = Objects.requireNonNull(texts);
  }

  // ------------------------------------------------------------------ E1-E5 (codes from typed
  // accessors)

  @ExceptionHandler(NotFoundException.class)
  ResponseEntity<ProblemDetailDto> notFound(
      NotFoundException e, HttpServletRequest rq, HttpServletResponse rs) {
    return problem(HttpStatus.NOT_FOUND, e.errorCode(), List.of(), Map.of(), rq, rs);
  }

  @ExceptionHandler(LifecycleViolationException.class)
  ResponseEntity<ProblemDetailDto> lifecycle(
      LifecycleViolationException e, HttpServletRequest rq, HttpServletResponse rs) {
    return problem(HttpStatus.CONFLICT, e.errorCode(), List.of(), Map.of(), rq, rs);
  }

  @ExceptionHandler(JobRefusedException.class)
  ResponseEntity<ProblemDetailDto> jobRefused(
      JobRefusedException e, HttpServletRequest rq, HttpServletResponse rs) {
    return problem(HttpStatus.CONFLICT, e.errorCode(), List.of(), Map.of(), rq, rs);
  }

  @ExceptionHandler(ConcurrentUpdateException.class)
  ResponseEntity<ProblemDetailDto> concurrent(
      ConcurrentUpdateException e, HttpServletRequest rq, HttpServletResponse rs) {
    return problem(HttpStatus.CONFLICT, e.errorCode(), List.of(), Map.of(), rq, rs);
  }

  @ExceptionHandler(MissingSnapshotException.class)
  ResponseEntity<ProblemDetailDto> missingSnapshot(
      MissingSnapshotException e, HttpServletRequest rq, HttpServletResponse rs) {
    return problem(HttpStatus.CONFLICT, e.errorCode(), List.of(), Map.of(), rq, rs);
  }

  // ------------------------------------------------------------------ E6-E8 (Specification
  // violations, 422)

  @ExceptionHandler(RuleViolationException.class)
  ResponseEntity<ProblemDetailDto> rules(
      RuleViolationException e, HttpServletRequest rq, HttpServletResponse rs) {
    return violations(e.violations(), path -> path, rq, rs);
  }

  @ExceptionHandler(SandboxRefusedException.class)
  ResponseEntity<ProblemDetailDto> sandbox(
      SandboxRefusedException e, HttpServletRequest rq, HttpServletResponse rs) {
    return violations(e.violations(), ApiExceptionHandler::whatIfPath, rq, rs); // DEC-API-06
  }

  @ExceptionHandler(UnknownStrategyException.class)
  ResponseEntity<ProblemDetailDto> unknownStrategy(
      UnknownStrategyException e, HttpServletRequest rq, HttpServletResponse rs) {
    Map<String, String> args = Map.of("validNames", String.join(", ", e.validNames()));
    FieldErrorDto field =
        new FieldErrorDto(
            STRATEGY_ROOT + "strategyName",
            UnknownStrategyException.CODE,
            "unknown strategy; valid names: "
                + String.join(", ", e.validNames())); // requested name never echoed
    return problem(
        HttpStatus.UNPROCESSABLE_CONTENT,
        UnknownStrategyException.CODE,
        List.of(field),
        args,
        rq,
        rs);
  }

  // ------------------------------------------------------------------ E9 Bean Validation (422,
  // DEC-API-05)

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<ProblemDetailDto> invalidBody(
      MethodArgumentNotValidException e, HttpServletRequest rq, HttpServletResponse rs) {
    String prefix =
        e.getBindingResult().getTarget() instanceof StrategyConfigDto
            ? STRATEGY_ROOT
            : ""; // DEC-API-06
    List<FieldErrorDto> fields =
        e.getBindingResult().getFieldErrors().stream()
            .map(fe -> ValidationTexts.fieldError(prefix + fe.getField(), fe))
            .sorted(
                Comparator.comparing(FieldErrorDto::field).thenComparing(FieldErrorDto::errorCode))
            .toList();
    return problem(HttpStatus.UNPROCESSABLE_CONTENT, "ERR-VALIDATION", fields, Map.of(), rq, rs);
  }

  @ExceptionHandler(HandlerMethodValidationException.class)
  ResponseEntity<ProblemDetailDto> invalidParameters(
      HandlerMethodValidationException e, HttpServletRequest rq, HttpServletResponse rs) {
    List<FieldErrorDto> fields =
        e.getParameterValidationResults().stream()
            .flatMap(
                r ->
                    r.getResolvableErrors().stream()
                        .map(
                            err ->
                                ValidationTexts.parameterError(
                                    r.getMethodParameter().getParameterName(), err)))
            .sorted(
                Comparator.comparing(FieldErrorDto::field).thenComparing(FieldErrorDto::errorCode))
            .toList();
    return problem(HttpStatus.UNPROCESSABLE_CONTENT, "ERR-VALIDATION", fields, Map.of(), rq, rs);
  }

  // ------------------------------------------------------------------ E10-E19 (framework, fixed
  // codes)

  @ExceptionHandler(HttpMessageNotReadableException.class)
  ResponseEntity<ProblemDetailDto> unreadable(
      HttpMessageNotReadableException e, HttpServletRequest rq, HttpServletResponse rs) {
    return problem(
        HttpStatus.BAD_REQUEST,
        "ERR-MALFORMED-REQUEST",
        List.of(),
        Map.of(),
        rq,
        rs); // message never used
  }

  @ExceptionHandler({
    ApiParameterException.class,
    MethodArgumentTypeMismatchException.class,
    MissingServletRequestParameterException.class
  })
  ResponseEntity<ProblemDetailDto> badParameter(
      Exception e, HttpServletRequest rq, HttpServletResponse rs) {
    String name =
        switch (e) {
          case ApiParameterException p -> p.parameter();
          case MethodArgumentTypeMismatchException m -> m.getName();
          case MissingServletRequestParameterException m -> m.getParameterName();
          default -> "parameter";
        };
    FieldErrorDto field =
        new FieldErrorDto(name, "ERR-INVALID-PARAMETER", "Not a valid value for " + name + ".");
    return problem(
        HttpStatus.BAD_REQUEST,
        "ERR-INVALID-PARAMETER",
        List.of(field),
        Map.of("field", name),
        rq,
        rs);
  }

  @ExceptionHandler(UploadRejectedException.class)
  ResponseEntity<ProblemDetailDto> uploadRejected(
      UploadRejectedException e, HttpServletRequest rq, HttpServletResponse rs) {
    return problem(HttpStatus.BAD_REQUEST, e.errorCode(), List.of(), Map.of(), rq, rs);
  }

  @ExceptionHandler(MissingServletRequestPartException.class)
  ResponseEntity<ProblemDetailDto> missingPart(
      MissingServletRequestPartException e, HttpServletRequest rq, HttpServletResponse rs) {
    return problem(HttpStatus.BAD_REQUEST, "ERR-UPLOAD-NO-FILES", List.of(), Map.of(), rq, rs);
  }

  @ExceptionHandler(MaxUploadSizeExceededException.class)
  ResponseEntity<ProblemDetailDto> tooLarge(
      MaxUploadSizeExceededException e, HttpServletRequest rq, HttpServletResponse rs) {
    // Spring 7 also reports the Tomcat part limit as MaxUploadSizeExceededException: that is E15
    if (causeNamed(e, "FileCountLimitExceededException"))
      return problem(
          HttpStatus.BAD_REQUEST, "ERR-UPLOAD-TOO-MANY-FILES", List.of(), Map.of(), rq, rs);
    return problem(
        HttpStatus.CONTENT_TOO_LARGE, "ERR-UPLOAD-REQUEST-TOO-LARGE", List.of(), Map.of(), rq, rs);
  }

  @ExceptionHandler(MultipartException.class)
  ResponseEntity<ProblemDetailDto> multipart(
      MultipartException e, HttpServletRequest rq, HttpServletResponse rs) {
    String code =
        causeNamed(e, "FileCountLimitExceededException")
            ? "ERR-UPLOAD-TOO-MANY-FILES"
            : "ERR-UPLOAD-MALFORMED";
    return problem(HttpStatus.BAD_REQUEST, code, List.of(), Map.of(), rq, rs);
  }

  @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
  ResponseEntity<ProblemDetailDto> method(
      HttpRequestMethodNotSupportedException e, HttpServletRequest rq, HttpServletResponse rs) {
    if (e.getSupportedHttpMethods() != null)
      rs.setHeader(
          HttpHeaders.ALLOW,
          e.getSupportedHttpMethods().stream()
              .map(HttpMethod::name)
              .collect(Collectors.joining(", ")));
    return problem(
        HttpStatus.METHOD_NOT_ALLOWED, "ERR-METHOD-NOT-ALLOWED", List.of(), Map.of(), rq, rs);
  }

  @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
  ResponseEntity<ProblemDetailDto> mediaType(
      HttpMediaTypeNotSupportedException e, HttpServletRequest rq, HttpServletResponse rs) {
    return problem(
        HttpStatus.UNSUPPORTED_MEDIA_TYPE,
        "ERR-UNSUPPORTED-MEDIA-TYPE",
        List.of(),
        Map.of(),
        rq,
        rs);
  }

  @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
  ResponseEntity<ProblemDetailDto> notAcceptable(
      HttpMediaTypeNotAcceptableException e, HttpServletRequest rq, HttpServletResponse rs) {
    return problem(HttpStatus.NOT_ACCEPTABLE, "ERR-NOT-ACCEPTABLE", List.of(), Map.of(), rq, rs);
  }

  @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
  ResponseEntity<ProblemDetailDto> noRoute(
      Exception e, HttpServletRequest rq, HttpServletResponse rs) {
    return problem(HttpStatus.NOT_FOUND, "ERR-NOT-FOUND", List.of(), Map.of(), rq, rs);
  }

  // ------------------------------------------------------------------ E20-E23

  @ExceptionHandler(RejectedExecutionException.class)
  ResponseEntity<ProblemDetailDto> stopping(
      RejectedExecutionException e, HttpServletRequest rq, HttpServletResponse rs) {
    rs.setHeader(HttpHeaders.RETRY_AFTER, "30");
    return problem(
        HttpStatus.SERVICE_UNAVAILABLE, "ERR-SERVER-STOPPING", List.of(), Map.of(), rq, rs);
  }

  @ExceptionHandler({AsyncRequestNotUsableException.class})
  void clientGone(Exception e) { // E22: nothing can be written
    LOG.log(System.Logger.Level.DEBUG, "event=api.client_gone exception=" + e.getClass().getName());
  }

  @ExceptionHandler(Exception.class)
  ResponseEntity<ProblemDetailDto> internal(
      Exception e, HttpServletRequest rq, HttpServletResponse rs) {
    if (causeNamed(e, "ClientAbortException")) { // E22, Tomcat type matched by name
      clientGone(e);
      return null; // null = handled, no body written
    }
    Optional<String> code =
        (e instanceof IllegalStateException || e instanceof IllegalArgumentException)
            ? leadingCode(e.getMessage())
            : Optional.empty(); // E21 vs E23
    boolean ecsp =
        code.isPresent() || e.getClass().getName().startsWith("tr.edu.etu.singleton.ecsp.");
    String errorCode = code.orElse("ERR-INTERNAL");
    if (ecsp)
      LOG.log(
          System.Logger.Level.ERROR,
          "event=api.error status=500 code="
              + errorCode
              + " path="
              + rq.getRequestURI()
              + " exception="
              + e.getClass().getName(),
          e);
    else
      LOG.log(
          System.Logger.Level.ERROR,
          "event=api.error status=500 code="
              + errorCode
              + " path="
              + rq.getRequestURI()
              + " exception="
              + e.getClass().getName()); // library message may hold input
    return build(
        HttpStatus.INTERNAL_SERVER_ERROR,
        errorCode,
        texts.message("ERR-INTERNAL"),
        List.of(),
        rq,
        rs);
  }

  // ------------------------------------------------------------------ helpers

  private ResponseEntity<ProblemDetailDto> violations(
      List<Violation> list,
      UnaryOperator<String> pathMap,
      HttpServletRequest rq,
      HttpServletResponse rs) {
    List<FieldErrorDto> fields =
        list.stream()
            .map(
                v ->
                    new FieldErrorDto(
                        pathMap.apply(v.path()), v.code(), v.message())) // knownId not serialized
            .toList();
    return problem(HttpStatus.UNPROCESSABLE_CONTENT, list.get(0).code(), fields, Map.of(), rq, rs);
  }

  private static String whatIfPath(String domainPath) {
    return switch (domainPath) {
      case "strategy" -> STRATEGY_ROOT + "strategyName";
      default -> domainPath; // strategyConfig.parameters..., requirements (13.10)
    };
  }

  private ResponseEntity<ProblemDetailDto> problem(
      HttpStatus status,
      String code,
      List<FieldErrorDto> fields,
      Map<String, String> args,
      HttpServletRequest rq,
      HttpServletResponse rs) {
    LOG.log(
        System.Logger.Level.INFO,
        "event=api.error status="
            + status.value()
            + " code="
            + code
            + " path="
            + rq.getRequestURI());
    return build(status, code, texts.message(code, args), fields, rq, rs);
  }

  private static ResponseEntity<ProblemDetailDto> build(
      HttpStatus status,
      String code,
      String detail,
      List<FieldErrorDto> fields,
      HttpServletRequest rq,
      HttpServletResponse rs) {
    String requestId = Objects.requireNonNullElse(rs.getHeader("X-Request-Id"), "");
    ProblemDetailDto body =
        new ProblemDetailDto(
            "about:blank",
            status.getReasonPhrase(),
            status.value(),
            detail,
            rq.getRequestURI(),
            code,
            fields,
            requestId);
    return ResponseEntity.status(status).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(body);
  }

  /** "ERR-X", "ERR-X &lt;detail&gt;" and "ERR-X: &lt;detail&gt;" -> "ERR-X"; anything else (incl. "ERR-Xy...") -> empty. */
  private static Optional<String> leadingCode(String message) {
    if (message == null) return Optional.empty();
    Matcher m = ERROR_CODE.matcher(message);
    if (!m.lookingAt()) return Optional.empty();
    int end = m.end();
    boolean delimited =
        end == message.length() || message.charAt(end) == ' ' || message.charAt(end) == ':';
    return delimited ? Optional.of(m.group()) : Optional.empty();
  }

  private static boolean causeNamed(Throwable t, String simpleName) {
    for (Throwable c = t; c != null; c = c.getCause())
      if (c.getClass().getSimpleName().equals(simpleName)) return true;
    return false;
  }
}
