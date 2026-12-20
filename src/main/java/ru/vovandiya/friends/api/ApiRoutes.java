package ru.vovandiya.friends.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import ru.vovandiya.friends.db.User;
import ru.vovandiya.friends.db.UserSummary;
import ru.vovandiya.friends.service.AccountService;
import ru.vovandiya.friends.service.RegisteredUser;
import ru.vovandiya.friends.service.RegistrationException;
import ru.vovandiya.friends.web.Handler;
import ru.vovandiya.friends.web.Request;
import ru.vovandiya.friends.web.Response;
import ru.vovandiya.friends.web.WebServer;

public final class ApiRoutes {
    private static final String USER_ID_HEADER = "X-User-Id";

    private ApiRoutes() {
    }

    public static void register(WebServer server, AccountService accounts) {
        server.route("POST", "/users", api(request -> registerUser(request, accounts)));
        server.route("GET", "/users/me", api(request -> readProfile(request, accounts)));
        server.route("GET", "/users/me/invitees", api(request -> readInvitees(request, accounts)));
    }

    static Handler api(Endpoint endpoint) {
        return request -> {
            try {
                return endpoint.handle(request);
            } catch (ApiException exception) {
                return exception.toResponse();
            } catch (SQLException exception) {
                throw new IOException("Database request failed", exception);
            }
        };
    }

    private static Response registerUser(Request request, AccountService accounts) throws IOException, SQLException {
        ObjectNode body = Json.parseObject(request.body());
        JsonNode loginNode = body.get("login");
        if (loginNode == null || !loginNode.isTextual()) {
            throw ApiException.badRequest("invalid_login", "Field 'login' must be a string");
        }
        JsonNode codeNode = body.get("referralCode");
        if (codeNode != null && !codeNode.isNull() && !codeNode.isTextual()) {
            throw ApiException.badRequest("invalid_referral_code", "Field 'referralCode' must be a string");
        }
        String referralCode = codeNode == null || codeNode.isNull() ? null : codeNode.asText();
        RegisteredUser registered;
        try {
            registered = accounts.register(loginNode.asText(), referralCode);
        } catch (RegistrationException exception) {
            throw mapRegistrationFailure(exception);
        }
        ObjectNode response = Json.object();
        response.put("id", registered.id());
        response.put("login", registered.login());
        response.put("referralCode", registered.referralCode());
        if (registered.inviterId() != null) {
            response.put("inviterId", registered.inviterId().longValue());
        }
        return Json.json(200, response);
    }

    private static Response readProfile(Request request, AccountService accounts) throws SQLException {
        User user = requireCurrentUser(request, accounts);
        ObjectNode response = Json.object();
        response.put("id", user.id());
        response.put("login", user.login());
        response.put("referralCode", user.referralCode());
        return Json.json(200, response);
    }

    private static Response readInvitees(Request request, AccountService accounts) throws SQLException {
        User user = requireCurrentUser(request, accounts);
        return userList("invitees", accounts.listInvitees(user.id()));
    }

    static Response userList(String field, List<UserSummary> users) {
        ObjectNode response = Json.object();
        response.put("count", users.size());
        ArrayNode items = response.putArray(field);
        for (UserSummary user : users) {
            ObjectNode item = items.addObject();
            item.put("id", user.id());
            item.put("login", user.login());
        }
        return Json.json(200, response);
    }

    static User requireCurrentUser(Request request, AccountService accounts) throws SQLException {
        String header = request.header(USER_ID_HEADER);
        if (header == null || header.isBlank()) {
            throw ApiException.unauthorized("Header X-User-Id is required");
        }
        long userId;
        try {
            userId = Long.parseLong(header.trim());
        } catch (NumberFormatException exception) {
            throw ApiException.unauthorized("Header X-User-Id must be a numeric user ID");
        }
        return accounts.findUser(userId)
                .orElseThrow(() -> ApiException.unauthorized("User " + userId + " does not exist"));
    }

    private static ApiException mapRegistrationFailure(RegistrationException exception) {
        return switch (exception.reason()) {
            case INVALID_LOGIN -> ApiException.badRequest("invalid_login", exception.getMessage());
            case INVALID_REFERRAL_CODE -> ApiException.badRequest("invalid_referral_code", exception.getMessage());
            case UNKNOWN_REFERRAL_CODE -> ApiException.badRequest("unknown_referral_code", exception.getMessage());
            case LOGIN_TAKEN -> ApiException.conflict("login_taken", exception.getMessage());
        };
    }

    @FunctionalInterface
    interface Endpoint {
        Response handle(Request request) throws IOException, SQLException;
    }
}
