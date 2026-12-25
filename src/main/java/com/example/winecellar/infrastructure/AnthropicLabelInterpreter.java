package com.example.winecellar.infrastructure;

import com.example.winecellar.application.InterpretedLabel;
import com.example.winecellar.application.LabelInterpreter;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Anropar Anthropics Messages API direkt via RestClient - inte den
 * officiella Anthropic Java-SDK:n, för att slippa en ny beroende i den
 * deployade jaren för den här enda anropstypen (se docs/adr/0012-
 * label-scanning-llm-integration.md). API-nyckel/modell kommer från
 * miljövariabler, samma konfigurationsmönster som resten av appen
 * använder för hemligheter.
 */
@Component
public class AnthropicLabelInterpreter implements LabelInterpreter {

    /**
     * name/producer/vintage FÅR INTE gissas eller härledas - bara läsas
     * rakt av. country/region FÅR härledas (appellation, språk, druvsort
     * osv.) om de inte står utskrivna - se WINE-5.
     */
    private static final String PROMPT = """
            Du tittar på ett foto av en vinetikett. Läs ut följande fält om de går att
            läsa eller härleda, annars null:
            - name: vinets namn. Får ALDRIG gissas eller härledas - bara om det faktiskt
              går att läsa på etiketten.
            - producer: producentens namn. Får ALDRIG gissas eller härledas - bara om det
              faktiskt går att läsa på etiketten.
            - vintage: årgång som ett heltal. Får ALDRIG gissas eller härledas - bara om
              det faktiskt går att läsa på etiketten.
            - country: ursprungsland. Får härledas från övrig information på etiketten
              (t.ex. appellation, språk, druvsort) om det inte står utskrivet.
            - region: ursprungsregion. Får härledas på samma sätt som country.

            Svara ENDAST med ett JSON-objekt med exakt dessa fem nycklar, inget annat
            (ingen förklarande text, inga markdown-kodstaket). Sätt null för fält som
            inte kan läsas eller härledas. Exempel:
            {"name": "Barolo", "producer": "Pio Cesare", "vintage": 2018, "country": "Italien", "region": "Piemonte"}
            """;

    private final RestClient restClient;
    // Jackson 3 avvisar som standard text efter första JSON-värdet. extractJson kan lämna kvar sådant
    // (två {}-block i samma svar), och då ska det första fortfarande användas.
    private final JsonMapper jsonMapper = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();
    private final String model;

    public AnthropicLabelInterpreter(
            RestClient.Builder restClientBuilder,
            @Value("${winecellar.anthropic.api-key}") String apiKey,
            @Value("${winecellar.anthropic.model}") String model) {
        this.model = model;
        this.restClient = AnthropicApiClient.build(restClientBuilder, apiKey);
    }

    @Override
    public Optional<InterpretedLabel> interpret(byte[] imageData, String mimeType) {
        try {
            return parseInterpretedLabel(extractResponseText(callAnthropic(imageData, mimeType)));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private JsonNode callAnthropic(byte[] imageData, String mimeType) {
        String base64Image = Base64.getEncoder().encodeToString(imageData);
        Map<String, Object> requestBody = Map.of(
                "model", model,
                // claude-sonnet-5 visade sig i produktion lägga ett
                // "thinking"-block i svaret UTAN att ha bett om det - se
                // AnthropicApiClient.extractResponseText. Extraktionen är
                // strukturerad JSON, inget resonemang behövs här; disabled
                // stänger av det explicit istället för att förlita sig på
                // en oskriven default. max_tokens höjt från 1024 som
                // marginal ifall ett resonemangsblock ändå dyker upp.
                "thinking", Map.of("type", "disabled"),
                "max_tokens", 2048,
                "messages", List.of(Map.of(
                        "role", "user",
                        "content", List.of(
                                Map.of("type", "image", "source", Map.of(
                                        "type", "base64", "media_type", mimeType, "data", base64Image)),
                                Map.of("type", "text", "text", PROMPT)
                        )
                ))
        );
        return restClient.post()
                .body(requestBody)
                .retrieve()
                .body(JsonNode.class);
    }

    private static String extractResponseText(JsonNode response) {
        return AnthropicApiClient.extractResponseText(response);
    }

    /**
     * Modellen kan trots instruktionen råka bädda in JSON:en i löptext
     * eller markdown-kodstaket - extractJson plockar ut det yttersta
     * {}-blocket istället för att lita blint på att svaret är ren JSON.
     */
    private Optional<InterpretedLabel> parseInterpretedLabel(String text) {
        try {
            JsonNode json = jsonMapper.readTree(extractJson(text));
            String name = nullableText(json, "name");
            String producer = nullableText(json, "producer");
            Integer vintage = json.hasNonNull("vintage") ? json.get("vintage").asInt(0) : null;
            String country = nullableText(json, "country");
            String region = nullableText(json, "region");
            if (name == null && producer == null && vintage == null && country == null && region == null) {
                return Optional.empty();
            }
            return Optional.of(new InterpretedLabel(name, producer, vintage, country, region));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private static String nullableText(JsonNode json, String field) {
        return json.hasNonNull(field) ? json.get(field).asString("") : null;
    }

    private static String extractJson(String text) {
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        return start >= 0 && end > start ? text.substring(start, end + 1) : text;
    }
}
