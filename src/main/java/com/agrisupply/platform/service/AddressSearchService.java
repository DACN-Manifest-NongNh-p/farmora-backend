package com.agrisupply.platform.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

import com.agrisupply.platform.dto.VerificationDtos.AddressSuggestion;
import com.agrisupply.platform.dto.VerificationDtos.AddressSuggestions;
import com.agrisupply.platform.dto.VerificationDtos.PlaceDetail;

/**
 * Address suggestions for production areas and buyer head offices (SRD01-D09), through the Goong Places API so the
 * API key stays on the server. Without a key, or when Goong does not answer, the user types the address by hand.
 */
@Service
public class AddressSearchService {

    private static final Logger log = LoggerFactory.getLogger(AddressSearchService.class);
    private static final ParameterizedTypeReference<Map<String, Object>> JSON = new ParameterizedTypeReference<>() { };

    private final RestClient http = RestClient.create();
    private final String baseUrl;
    private final String apiKey;

    public AddressSearchService(@Value("${app.geo.goong-url:https://rsapi.goong.io}") String baseUrl,
                                @Value("${app.geo.goong-api-key:}") String apiKey) {
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.apiKey = apiKey;
    }

    public AddressSuggestions suggest(String input) {
        String text = input == null ? "" : input.trim();
        if (apiKey.isBlank() || text.length() < 3) {
            return new AddressSuggestions(!apiKey.isBlank(), List.of());
        }
        try {
            Map<String, Object> body = http.get()
                    .uri(UriComponentsBuilder.fromUriString(baseUrl + "/Place/AutoComplete")
                            .queryParam("api_key", apiKey).queryParam("input", text).queryParam("limit", 8)
                            .encode().build().toUri())
                    .retrieve().body(JSON);
            List<AddressSuggestion> suggestions = list(body == null ? null : body.get("predictions")).stream()
                    .map(prediction -> {
                        Map<?, ?> formatting = map(prediction.get("structured_formatting"));
                        return new AddressSuggestion(text(prediction.get("place_id")), text(prediction.get("description")),
                                text(formatting.get("main_text")), text(formatting.get("secondary_text")));
                    })
                    .filter(s -> s.placeRef() != null)
                    .toList();
            return new AddressSuggestions(true, suggestions);
        } catch (RestClientException failure) {
            log.warn("Address suggestions unavailable: {}", failure.getMessage());
            return new AddressSuggestions(false, List.of());
        }
    }

    /** The picked suggestion with its province, ward and coordinates. */
    public PlaceDetail place(String placeRef) {
        if (apiKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Address suggestions are not configured");
        }
        if (placeRef == null || placeRef.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Give the place of the picked suggestion");
        }
        Map<String, Object> body;
        try {
            body = http.get()
                    .uri(UriComponentsBuilder.fromUriString(baseUrl + "/Place/Detail")
                            .queryParam("api_key", apiKey).queryParam("place_id", placeRef).encode().build().toUri())
                    .retrieve().body(JSON);
        } catch (RestClientException failure) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The map service did not answer; enter the address by hand", failure);
        }
        Map<?, ?> result = map(body == null ? null : body.get("result"));
        Map<?, ?> location = map(map(result.get("geometry")).get("location"));
        if (location.get("lat") == null || location.get("lng") == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Place not found");
        }
        Map<?, ?> compound = map(result.get("compound"));
        return new PlaceDetail(placeRef, text(result.get("formatted_address")), text(compound.get("province")),
                text(compound.get("commune")), number(location.get("lat")), number(location.get("lng")));
    }

    private static List<Map<?, ?>> list(Object value) {
        if (!(value instanceof List<?> items)) {
            return List.of();
        }
        return items.stream().filter(Map.class::isInstance).<Map<?, ?>>map(item -> (Map<?, ?>) item).toList();
    }

    private static Map<?, ?> map(Object value) {
        return value instanceof Map<?, ?> map ? map : Map.of();
    }

    private static String text(Object value) {
        return value == null ? null : value.toString();
    }

    /** Six decimals, as stored (NUMERIC(9, 6)). */
    private static BigDecimal number(Object value) {
        return new BigDecimal(value.toString()).setScale(6, java.math.RoundingMode.HALF_UP);
    }
}
