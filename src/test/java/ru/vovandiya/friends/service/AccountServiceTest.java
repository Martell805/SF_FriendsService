package ru.vovandiya.friends.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import ru.vovandiya.friends.TestDatabase;
import ru.vovandiya.friends.db.Database;
import ru.vovandiya.friends.db.Friendships;
import ru.vovandiya.friends.db.Referral;
import ru.vovandiya.friends.db.Referrals;
import ru.vovandiya.friends.db.User;
import ru.vovandiya.friends.db.UserSummary;
import ru.vovandiya.friends.db.Users;

@EnabledIfEnvironmentVariable(named = "FRIENDS_DB_TEST", matches = "(?i)true")
class AccountServiceTest {
    private final Database database = Database.fromEnvironment();
    private final AccountService accounts = new AccountService(database);

    @Test
    void registersUserWithPersistentCodeAndWithoutInviter() throws SQLException {
        String login = TestDatabase.newLogin();
        try {
            RegisteredUser registered = accounts.register(login, null);

            assertTrue(registered.id() > 0);
            assertEquals(login, registered.login());
            assertTrue(registered.referralCode().matches("[A-Z0-9]{8}"));
            assertNull(registered.inviterId());
            User stored = accounts.findUser(registered.id()).orElseThrow();
            assertEquals(new User(registered.id(), login, registered.referralCode()), stored);
            Optional<User> byCode = database.transaction(
                    connection -> new Users(connection).findByReferralCode(registered.referralCode()));
            assertEquals(Optional.of(stored), byCode);
            assertTrue(accounts.listInvitees(registered.id()).isEmpty());
            assertTrue(accounts.findUser(-1).isEmpty());
        } finally {
            TestDatabase.deleteUsers(database, login);
        }
    }

    @Test
    void registersInviteeWithReferralAndKeepsInviterRecord() throws SQLException {
        String inviterLogin = TestDatabase.newLogin();
        String inviteeLogin = TestDatabase.newLogin();
        try {
            RegisteredUser inviter = accounts.register(inviterLogin, null);
            RegisteredUser invitee = accounts.register(inviteeLogin, inviter.referralCode());

            assertEquals(Long.valueOf(inviter.id()), invitee.inviterId());
            assertEquals(inviteeLogin, invitee.login());
            assertNotEquals(inviter.referralCode(), invitee.referralCode());
            assertTrue(invitee.referralCode().matches("[A-Z0-9]{8}"));
            User inviterAfter = accounts.findUser(inviter.id()).orElseThrow();
            assertEquals(new User(inviter.id(), inviterLogin, inviter.referralCode()), inviterAfter);
            assertEquals(Optional.of(new Referral(inviter.id(), invitee.id())),
                    database.transaction(connection -> new Referrals(connection).findByInvitee(invitee.id())));
            assertEquals(List.of(new UserSummary(invitee.id(), inviteeLogin)), accounts.listInvitees(inviter.id()));
            assertTrue(accounts.listInvitees(invitee.id()).isEmpty());
            boolean friends = database.transaction(
                    connection -> new Friendships(connection).exists(inviter.id(), invitee.id()));
            assertFalse(friends);
        } finally {
            TestDatabase.deleteUsers(database, inviteeLogin, inviterLogin);
        }
    }
    @Test
    void repeatsCodeGenerationWhenGeneratedCodeIsTaken() throws SQLException {
        String existingLogin = TestDatabase.newLogin();
        String freshLogin = TestDatabase.newLogin();
        String takenCode = TestDatabase.newCode();
        String freeCode = TestDatabase.newCode();
        try {
            User existing = database.transaction(
                    connection -> new Users(connection).tryCreate(existingLogin, takenCode).orElseThrow());
            AccountService retrying = new AccountService(database, sequence(takenCode, freeCode));

            RegisteredUser registered = retrying.register(freshLogin, null);

            assertEquals(freeCode, registered.referralCode());
            assertNull(registered.inviterId());
            assertEquals(1, TestDatabase.countUsers(database, freshLogin));
            User storedExisting = database.transaction(
                    connection -> new Users(connection).findById(existing.id())).orElseThrow();
            assertEquals(new User(existing.id(), existingLogin, takenCode), storedExisting);
            assertEquals(Optional.of(new User(registered.id(), freshLogin, freeCode)),
                    database.transaction(connection -> new Users(connection).findById(registered.id())));
        } finally {
            TestDatabase.deleteUsers(database, freshLogin, existingLogin);
        }
    }

    @Test
    void rejectsRegistrationWhenEveryGeneratedCodeCollides() throws SQLException {
        String existingLogin = TestDatabase.newLogin();
        String freshLogin = TestDatabase.newLogin();
        String takenCode = TestDatabase.newCode();
        try {
            User existing = database.transaction(
                    connection -> new Users(connection).tryCreate(existingLogin, takenCode).orElseThrow());
            assertTrue(existing.id() > 0);
            AccountService failing = new AccountService(database, () -> takenCode);

            assertThrows(IllegalStateException.class, () -> failing.register(freshLogin, null));
            assertEquals(0, TestDatabase.countUsers(database, freshLogin));

            assertThrows(IllegalStateException.class, () -> failing.register(freshLogin, null));
            assertEquals(0, TestDatabase.countUsers(database, freshLogin));
        } finally {
            TestDatabase.deleteUsers(database, freshLogin, existingLogin);
        }
    }

    @Test
    void rejectsUnknownReferralCodeWithoutCreatingRecords() throws SQLException {
        String login = TestDatabase.newLogin();
        String unknownCode = TestDatabase.newCode();
        try {
            RegistrationException failure = assertThrows(RegistrationException.class,
                    () -> accounts.register(login, unknownCode));

            assertEquals(RegistrationException.Reason.UNKNOWN_REFERRAL_CODE, failure.reason());
            assertEquals(0, TestDatabase.countUsers(database, login));
            assertTrue(database.transaction(
                    connection -> new Users(connection).findByReferralCode(unknownCode)).isEmpty());

            assertThrows(RegistrationException.class, () -> accounts.register(login, unknownCode));
            assertEquals(0, TestDatabase.countUsers(database, login));
        } finally {
            TestDatabase.deleteUsers(database, login);
        }
    }

    @Test
    void rejectsTakenLoginBeforeLookingUpReferralCode() throws SQLException {
        String login = TestDatabase.newLogin();
        String unknownCode = TestDatabase.newCode();
        try {
            accounts.register(login, null);
            RegistrationException failure = assertThrows(RegistrationException.class,
                    () -> accounts.register(login, unknownCode));

            assertEquals(RegistrationException.Reason.LOGIN_TAKEN, failure.reason());
            assertEquals(1, TestDatabase.countUsers(database, login));
            assertTrue(database.transaction(
                    connection -> new Users(connection).findByReferralCode(unknownCode)).isEmpty());
        } finally {
            TestDatabase.deleteUsers(database, login);
        }
    }

    @Test
    void rejectsTakenLoginAndKeepsExistingUserAndInvitation() throws SQLException {
        String inviterLogin = TestDatabase.newLogin();
        String login = TestDatabase.newLogin();
        try {
            RegisteredUser inviter = accounts.register(inviterLogin, null);
            RegisteredUser original = accounts.register(login, inviter.referralCode());
            List<UserSummary> expectedInvitees = List.of(new UserSummary(original.id(), login));

            RegistrationException failure = assertThrows(RegistrationException.class,
                    () -> accounts.register(login, inviter.referralCode()));

            assertEquals(RegistrationException.Reason.LOGIN_TAKEN, failure.reason());
            assertEquals(1, TestDatabase.countUsers(database, login));
            assertEquals(expectedInvitees, accounts.listInvitees(inviter.id()));
            assertThrows(RegistrationException.class, () -> accounts.register(login, null));
            assertEquals(1, TestDatabase.countUsers(database, login));
            assertEquals(new User(original.id(), login, original.referralCode()),
                    accounts.findUser(original.id()).orElseThrow());
            assertEquals(expectedInvitees, accounts.listInvitees(inviter.id()));
        } finally {
            TestDatabase.deleteUsers(database, login, inviterLogin);
        }
    }

    @Test
    void rejectsBlankLoginAndReferralCodeWithoutTouchingDatabase() {
        RegistrationException blankLogin = assertThrows(RegistrationException.class,
                () -> accounts.register("   ", null));
        assertEquals(RegistrationException.Reason.INVALID_LOGIN, blankLogin.reason());

        RegistrationException nullLogin = assertThrows(RegistrationException.class,
                () -> accounts.register(null, null));
        assertEquals(RegistrationException.Reason.INVALID_LOGIN, nullLogin.reason());

        RegistrationException blankCode = assertThrows(RegistrationException.class,
                () -> accounts.register(TestDatabase.newLogin(), " "));
        assertEquals(RegistrationException.Reason.INVALID_REFERRAL_CODE, blankCode.reason());
    }

    private static ReferralCodeGenerator sequence(String... codes) {
        Iterator<String> iterator = List.of(codes).iterator();
        return iterator::next;
    }
}
