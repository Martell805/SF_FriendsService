package ru.vovandiya.friends.api;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import ru.vovandiya.friends.db.FriendRequest;
import ru.vovandiya.friends.db.RequestStatus;
import ru.vovandiya.friends.service.AccountService;
import ru.vovandiya.friends.service.FriendRequestException;
import ru.vovandiya.friends.service.FriendRequestService;
import ru.vovandiya.friends.web.Handler;
import ru.vovandiya.friends.web.Request;
import ru.vovandiya.friends.web.WebServer;

public final class FriendRequestRoutes {
    private static final int MAX_BODY_BYTES = 1024;
    private static final ObjectReader ID_READER = new ObjectMapper().reader()
            .with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
            .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private FriendRequestRoutes() {
    }

    public static void register(WebServer server, AccountService accounts, FriendRequestService requests) {
        server.route("POST", "/friend-requests", authenticated(accounts, (request, userId) ->
                toJson(requests.send(userId, readId(request, "recipientId")))));
        server.route("GET", "/friend-requests/incoming", authenticated(accounts, (request, userId) ->
                incoming(requests.incoming(userId))));
        server.route("POST", "/friend-requests/accept", authenticated(accounts, (request, userId) ->
                toJson(requests.decide(userId, readId(request, "requestId"), RequestStatus.ACCEPTED))));
        server.route("POST", "/friend-requests/reject", authenticated(accounts, (request, userId) ->
                toJson(requests.decide(userId, readId(request, "requestId"), RequestStatus.REJECTED))));
    }

    private static Handler authenticated(AccountService accounts, Action action) {
        return ApiRoutes.api(request -> {
            long userId = ApiRoutes.requireCurrentUser(request, accounts).id();
            try {
                return Json.json(200, action.handle(request, userId));
            } catch (FriendRequestException exception) {
                throw mapFailure(exception);
            }
        });
    }

    private static long readId(Request request, String field) throws IOException {
        byte[] bytes = request.body().readNBytes(MAX_BODY_BYTES + 1);
        if (bytes.length > MAX_BODY_BYTES) {
            throw ApiException.badRequest("invalid_json", "Request body exceeds 1024 bytes");
        }
        JsonNode body;
        try {
            body = ID_READER.readTree(bytes);
        } catch (JsonProcessingException exception) {
            throw ApiException.badRequest("invalid_json", "Malformed JSON body");
        }
        if (body == null || !body.isObject() || body.size() != 1 || !body.has(field)) {
            throw ApiException.badRequest("invalid_json", "Expected an object containing only '" + field + "'");
        }
        JsonNode id = body.get(field);
        if (!id.isIntegralNumber() || !id.canConvertToLong() || id.longValue() <= 0) {
            throw ApiException.badRequest("invalid_id", "Field '" + field + "' must be a positive integer");
        }
        return id.longValue();
    }

    private static ObjectNode incoming(List<FriendRequest> requests) {
        ObjectNode response = Json.object();
        response.put("count", requests.size());
        ArrayNode items = response.putArray("requests");
        for (FriendRequest request : requests) {
            items.add(toJson(request));
        }
        return response;
    }

    private static ObjectNode toJson(FriendRequest request) {
        ObjectNode body = Json.object();
        body.put("id", request.id());
        body.put("senderId", request.senderId());
        body.put("recipientId", request.recipientId());
        body.put("status", request.status().name().toLowerCase(Locale.ROOT));
        return body;
    }

    private static ApiException mapFailure(FriendRequestException exception) {
        String code = exception.reason().name().toLowerCase(Locale.ROOT);
        String message = exception.getMessage();
        return switch (exception.reason()) {
            case SELF_REQUEST -> ApiException.badRequest(code, message);
            case NOT_RECIPIENT -> new ApiException(403, code, message);
            case RECIPIENT_NOT_FOUND, REQUEST_NOT_FOUND -> new ApiException(404, code, message);
            case ALREADY_FRIENDS, INCOMING_REQUEST_EXISTS, DECISION_CONFLICT -> ApiException.conflict(code, message);
        };
    }

    @FunctionalInterface
    private interface Action {
        ObjectNode handle(Request request, long userId) throws IOException, SQLException;
    }
}
