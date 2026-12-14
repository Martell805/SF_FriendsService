package ru.vovandiya.friends.service;

public record RegisteredUser(long id, String login, String referralCode, Long inviterId) {
}
