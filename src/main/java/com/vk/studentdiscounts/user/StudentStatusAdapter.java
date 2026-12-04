package com.vk.studentdiscounts.user;

import com.vk.studentdiscounts.error.ApiException;
import com.vk.studentdiscounts.error.ErrorCode;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class StudentStatusAdapter {
    public enum Status { VERIFIED, NOT_VERIFIED, UNKNOWN }

    public record Result(Status status) {}
    private record ProviderResponse(UUID subject, Status status) {}

    private final RestClient provider;

    public StudentStatusAdapter(@Value("${sd.auth.student-status.provider-url:}") String url) {
        if (url.isBlank()) {
            provider = null;
            return;
        }
        URI endpoint = URI.create(url);
        if (!"https".equalsIgnoreCase(endpoint.getScheme()) || endpoint.getHost() == null
                || endpoint.getUserInfo() != null || endpoint.getQuery() != null || endpoint.getFragment() != null) {
            throw new IllegalArgumentException("Student status provider requires an HTTPS base URL");
        }
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(3));
        provider = RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    public Result lookup(UUID subject) {
        if (provider == null) {
            return new Result(Status.UNKNOWN);
        }
        try {
            var reply = provider.get().uri("/students/{subject}/status", subject)
                    .retrieve().body(ProviderResponse.class);
            if (reply != null && subject.equals(reply.subject()) && reply.status() != null) {
                return new Result(reply.status());
            }
        } catch (RestClientException ex) {
            throw new ApiException(ErrorCode.STUDENT_STATUS_UNAVAILABLE);
        }
        throw new ApiException(ErrorCode.STUDENT_STATUS_UNAVAILABLE);
    }
}
