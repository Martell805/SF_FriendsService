package ru.vovandiya.friends.db;

public record FriendRequest(long id, long senderId, long recipientId, RequestStatus status) {
}
