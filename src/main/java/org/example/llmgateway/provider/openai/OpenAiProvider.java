package org.example.llmgateway.provider.openai;

import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import org.example.llmgateway.provider.ChatProvider;
import org.example.llmgateway.provider.FinishReason;
import org.example.llmgateway.provider.Message;
import org.example.llmgateway.provider.ProviderException;
import org.example.llmgateway.provider.ProviderException.Kind;
import org.example.llmgateway.provider.ProviderRequest;
import org.example.llmgateway.provider.ProviderResponse;
import org.example.llmgateway.provider.Usage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
public class OpenAiProvider implements ChatProvider {

    private static final Logger log = LoggerFactory.getLogger(OpenAiProvider.class);

    private final RestClient client;
    private final HttpClient httpClient;
    private final Duration readTimeout;
    private final String apiKey;

    public OpenAiProvider(OpenAiProperties properties, RestClient.Builder builder) {
        this.client = builder.baseUrl(properties.baseUrl()).build();
        this.httpClient = HttpClient.newBuilder().connectTimeout(properties.connectTimeout()).build();
        this.readTimeout = properties.readTimeout();
        this.apiKey = properties.apiKey();
    }

    @Override
    public String name() {
        return "openai";
    }

    @Override
    public ProviderResponse chat(ProviderRequest request) {
        if (!StringUtils.hasText(apiKey)) {
            throw new ProviderException(Kind.MISCONFIGURED, "The gateway has no OpenAI API key configured");
        }
        try {
            return toResponse(clientWithTimeout(request.timeout()).post()
                    .uri("/chat/completions")
                    .headers(headers -> headers.setBearerAuth(apiKey))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(toApiRequest(request))
                    .retrieve()
                    .body(OpenAiApi.Response.class));
        } catch (RestClientResponseException e) {
            throw toProviderException(e);
        } catch (RestClientException e) {
            if (isTimeout(e)) {
                throw new ProviderException(Kind.TIMEOUT, "OpenAI did not respond in time", null, e);
            }
            throw new ProviderException(Kind.UNAVAILABLE, "The call to OpenAI failed", null, e);
        }
    }

    /** RestClient takes its timeout from the request factory, so each call gets its own over the shared connections. */
    private RestClient clientWithTimeout(Duration timeout) {
        var requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(timeout.compareTo(readTimeout) < 0 ? timeout : readTimeout);
        return client.mutate().requestFactory(requestFactory).build();
    }

    private static OpenAiApi.Request toApiRequest(ProviderRequest request) {
        return new OpenAiApi.Request(request.model(),
                request.messages().stream().map(OpenAiProvider::toApiMessage).toList(), request.maxTokens());
    }

    private static OpenAiApi.RequestMessage toApiMessage(Message message) {
        String role = switch (message.role()) {
            case SYSTEM -> "developer"; // OpenAI's replacement for "system" on current models
            case USER -> "user";
            case ASSISTANT -> "assistant";
        };
        return new OpenAiApi.RequestMessage(role, message.content());
    }

    private static ProviderResponse toResponse(OpenAiApi.Response response) {
        if (response == null || response.choices() == null || response.choices().isEmpty()
                || response.choices().getFirst().message() == null || response.usage() == null) {
            throw new ProviderException(Kind.UNAVAILABLE, "OpenAI returned an incomplete response");
        }
        OpenAiApi.Choice choice = response.choices().getFirst();
        Usage usage = new Usage(response.usage().promptTokens(), response.usage().completionTokens());
        if (choice.message().refusal() != null) {
            return new ProviderResponse(choice.message().refusal(), FinishReason.REFUSAL, usage);
        }
        FinishReason finishReason = switch (choice.finishReason()) {
            case "stop" -> FinishReason.STOP;
            case "length" -> FinishReason.LENGTH;
            case "content_filter" -> FinishReason.REFUSAL;
            case null, default -> FinishReason.OTHER;
        };
        // Content is null when the limit was used up before any visible text.
        String content = choice.message().content() == null ? "" : choice.message().content();
        return new ProviderResponse(content, finishReason, usage);
    }

    private static ProviderException toProviderException(RestClientResponseException e) {
        int status = e.getStatusCode().value();
        OpenAiApi.Error error = readError(e);
        log.warn("OpenAI returned {} (code {})", status, error.code());

        // An exhausted quota is also a 429, but waiting does not help.
        if (status == 401 || status == 403 || status == 404 || "insufficient_quota".equals(error.code())) {
            return new ProviderException(Kind.MISCONFIGURED,
                    "OpenAI rejected the gateway's key, quota or model (status %d)".formatted(status), null, e);
        }
        if (status == 429) {
            return new ProviderException(Kind.RATE_LIMITED, "OpenAI is rate limiting the gateway", retryAfter(e), e);
        }
        if (status == 408) {
            return new ProviderException(Kind.TIMEOUT, "OpenAI timed out", null, e);
        }
        if (status >= 500) {
            return new ProviderException(Kind.UNAVAILABLE, "OpenAI failed with status " + status, retryAfter(e), e);
        }
        String reason = error.message() == null ? "status " + status : error.message();
        return new ProviderException(Kind.INVALID_REQUEST, "OpenAI rejected the request: " + reason, null, e);
    }

    /** Error bodies can come from proxies in between, so anything unreadable counts as having no details. */
    private static OpenAiApi.Error readError(RestClientResponseException e) {
        try {
            OpenAiApi.ErrorResponse body = e.getResponseBodyAs(OpenAiApi.ErrorResponse.class);
            if (body != null && body.error() != null) {
                return body.error();
            }
        } catch (RuntimeException unreadable) {
            log.debug("Could not parse OpenAI error body", unreadable);
        }
        return new OpenAiApi.Error(null, null);
    }

    private static Duration retryAfter(RestClientResponseException e) {
        HttpHeaders headers = e.getResponseHeaders();
        String value = headers == null ? null : headers.getFirst(HttpHeaders.RETRY_AFTER);
        // The header may also hold a date; that form is ignored.
        return value != null && value.matches("\\d{1,6}") ? Duration.ofSeconds(Long.parseLong(value)) : null;
    }

    private static boolean isTimeout(Throwable e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof HttpTimeoutException) {
                return true;
            }
        }
        return false;
    }
}
