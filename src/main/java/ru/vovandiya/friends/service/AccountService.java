package ru.vovandiya.friends.service;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import ru.vovandiya.friends.db.Database;
import ru.vovandiya.friends.db.Referral;
import ru.vovandiya.friends.db.Referrals;
import ru.vovandiya.friends.db.User;
import ru.vovandiya.friends.db.UserSummary;
import ru.vovandiya.friends.db.Users;

public final class AccountService {
    private static final int CODE_ATTEMPTS = 10;
    private static final String UNIQUE_VIOLATION = "23505";

    private final Database database;
    private final ReferralCodeGenerator codeGenerator;

    public AccountService(Database database) {
        this(database, new RandomReferralCodeGenerator());
    }

    public AccountService(Database database, ReferralCodeGenerator codeGenerator) {
        this.database = database;
        this.codeGenerator = codeGenerator;
    }

    public RegisteredUser register(String login, String referralCode) throws SQLException {
        if (login == null || login.isBlank()) {
            throw new RegistrationException(RegistrationException.Reason.INVALID_LOGIN, "Login must not be blank");
        }
        if (referralCode != null && referralCode.isBlank()) {
            throw new RegistrationException(RegistrationException.Reason.INVALID_REFERRAL_CODE,
                    "Referral code must not be blank");
        }
        return database.transaction(connection -> {
            Users users = new Users(connection);
            if (users.findByLogin(login).isPresent()) {
                throw new RegistrationException(RegistrationException.Reason.LOGIN_TAKEN,
                        "Login '" + login + "' is already taken");
            }
            Long inviterId = null;
            if (referralCode != null) {
                inviterId = users.findByReferralCode(referralCode)
                        .map(User::id)
                        .orElseThrow(() -> new RegistrationException(
                                RegistrationException.Reason.UNKNOWN_REFERRAL_CODE,
                                "No user has referral code '" + referralCode + "'"));
            }
            User created = createWithUniqueCode(users, login);
            if (inviterId != null) {
                new Referrals(connection).add(new Referral(inviterId, created.id()));
            }
            return new RegisteredUser(created.id(), created.login(), created.referralCode(), inviterId);
        });
    }

    public Optional<User> findUser(long userId) throws SQLException {
        return database.transaction(connection -> new Users(connection).findById(userId));
    }

    public List<UserSummary> listInvitees(long inviterId) throws SQLException {
        return database.transaction(connection -> new Referrals(connection).listInvitees(inviterId));
    }

    private User createWithUniqueCode(Users users, String login) throws SQLException {
        for (int attempt = 0; attempt < CODE_ATTEMPTS; attempt++) {
            String code = codeGenerator.generate();
            try {
                Optional<User> created = users.tryCreate(login, code);
                if (created.isPresent()) {
                    return created.get();
                }
            } catch (SQLException exception) {
                if (UNIQUE_VIOLATION.equals(exception.getSQLState())) {
                    throw new RegistrationException(RegistrationException.Reason.LOGIN_TAKEN,
                            "Login '" + login + "' is already taken");
                }
                throw exception;
            }
        }
        throw new IllegalStateException("Failed to generate a unique referral code after "
                + CODE_ATTEMPTS + " attempts");
    }
}
