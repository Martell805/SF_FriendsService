package ru.vovandiya.friends.service;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import ru.vovandiya.friends.db.Database;
import ru.vovandiya.friends.db.FriendRequest;
import ru.vovandiya.friends.db.FriendRequests;
import ru.vovandiya.friends.db.Friendships;
import ru.vovandiya.friends.db.RequestStatus;
import ru.vovandiya.friends.db.Users;
import ru.vovandiya.friends.service.FriendRequestException.Reason;

public final class FriendRequestService {
    private final Database database;

    public FriendRequestService(Database database) {
        this.database = database;
    }

    public FriendRequest send(long senderId, long recipientId) throws SQLException {
        if (senderId == recipientId) {
            throw new FriendRequestException(Reason.SELF_REQUEST, "Cannot send a friend request to yourself");
        }
        return database.transaction(connection -> {
            if (new Users(connection).findById(recipientId).isEmpty()) {
                throw new FriendRequestException(Reason.RECIPIENT_NOT_FOUND, "Recipient does not exist");
            }
            if (new Friendships(connection).exists(senderId, recipientId)) {
                throw new FriendRequestException(Reason.ALREADY_FRIENDS, "Users are already friends");
            }

            FriendRequests requests = new FriendRequests(connection);
            Optional<FriendRequest> pending = requests.findPendingBetween(senderId, recipientId);
            if (pending.isEmpty()) {
                return requests.add(senderId, recipientId);
            }
            if (pending.get().senderId() != senderId) {
                throw new FriendRequestException(Reason.INCOMING_REQUEST_EXISTS,
                        "There is already an incoming request from this user");
            }
            return pending.get();
        });
    }

    public List<FriendRequest> incoming(long userId) throws SQLException {
        return database.transaction(connection -> new FriendRequests(connection).listPendingFor(userId));
    }

    public FriendRequest decide(long userId, long requestId, RequestStatus decision) throws SQLException {
        return database.transaction(connection -> {
            FriendRequests requests = new FriendRequests(connection);
            Optional<FriendRequest> updated = requests.decide(requestId, userId, decision);
            if (updated.isPresent()) {
                FriendRequest request = updated.get();
                if (decision == RequestStatus.ACCEPTED) {
                    new Friendships(connection).add(request.senderId(), request.recipientId());
                }
                return request;
            }

            // Повтор принятия не должен восстанавливать уже удалённую дружбу.
            FriendRequest existing = requests.findById(requestId).orElseThrow(() ->
                    new FriendRequestException(Reason.REQUEST_NOT_FOUND, "Friend request does not exist"));
            if (existing.recipientId() != userId) {
                throw new FriendRequestException(Reason.NOT_RECIPIENT, "Only the recipient can decide on a request");
            }
            if (existing.status() != decision) {
                throw new FriendRequestException(Reason.DECISION_CONFLICT, "Cannot change a previous decision");
            }
            return existing;
        });
    }
}
