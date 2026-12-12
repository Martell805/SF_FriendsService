INSERT INTO users (login, referral_code)
VALUES ('user1', 'DEMO0001'),
       ('user2', 'DEMO0002'),
       ('user3', 'DEMO0003'),
       ('user4', 'DEMO0004'),
       ('user5', 'DEMO0005');

SELECT id, login, referral_code FROM users WHERE login IN ('user1', 'user2', 'user3', 'user4', 'user5') ORDER BY login;
