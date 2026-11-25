package com.lc.aiphotoediting.auth;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;

    public AuthService(UserRepository users, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public User register(String username, String password) {
        if (users.existsByUsername(username)) {
            throw new UsernameTakenException();
        }

        User user = new User(username, passwordEncoder.encode(password));
        try {
            return users.saveAndFlush(user);
        } catch (DataIntegrityViolationException exception) {
            // 并发注册时唯一索引是最后一道防线
            throw new UsernameTakenException();
        }
    }

    @Transactional(readOnly = true)
    public User authenticate(String username, String password) {
        return users.findByUsername(username)
                .filter(user -> passwordEncoder.matches(password, user.getPasswordHash()))
                .orElseThrow(InvalidCredentialsException::new);
    }
}
