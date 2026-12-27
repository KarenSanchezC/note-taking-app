package note.taking.services;

import lombok.RequiredArgsConstructor;
import note.taking.error.UsernameTakenException;
import note.taking.models.User;
import note.taking.models.UserRepository;
import note.taking.models.dto.LoginRequest;
import note.taking.models.dto.RegisterRequest;
import note.taking.models.dto.TokenResponse;
import org.springframework.dao.DataIntegrityViolationException;
import note.taking.error.LoginFailedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;

    public void register(RegisterRequest request) {
        if (userRepository.existsByUsername(request.username())) {
            throw new UsernameTakenException(request.username());
        }
        try {
            userRepository.saveAndFlush(new User(request.username(), passwordEncoder.encode(request.password())));
        } catch (DataIntegrityViolationException e) {
            // Two people registered the same name at the same moment; the unique constraint caught it.
            throw new UsernameTakenException(request.username());
        }
    }

    public TokenResponse login(LoginRequest request) {
        Optional<User> user = userRepository.findByUsername(request.username());

        if (user.isEmpty()) {
            throw new LoginFailedException(request.username());
        }
        if (!passwordEncoder.matches(request.password(), user.get().getPasswordHash())) {
            throw new LoginFailedException(request.username());
        }
        return tokenService.issue(user.get().getUsername());
    }
}
