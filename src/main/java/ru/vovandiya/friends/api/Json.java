package ru.vovandiya.friends.api;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.InputStream;
import ru.vovandiya.friends.web.Response;

public final class Json {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private Json() {
    }

    public static ObjectNode parseObject(InputStream body) throws IOException {
        JsonNode node;
        try {
            node = MAPPER.readTree(body);
        } catch (JsonProcessingException exception) {
            throw ApiException.badRequest("invalid_json", "Malformed JSON body");
        }
        if (node == null || !node.isObject()) {
            throw ApiException.badRequest("invalid_json", "Expected a JSON object");
        }
        return (ObjectNode) node;
    }

    public static ObjectNode object() {
        return MAPPER.createObjectNode();
    }

    public static Response json(int status, JsonNode body) {
        try {
            return Response.json(status, MAPPER.writeValueAsString(body));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Failed to serialize JSON response", exception);
        }
    }

    public static Response error(int status, String error, String message) {
        ObjectNode body = object();
        body.put("error", error);
        body.put("message", message);
        return json(status, body);
    }
}
