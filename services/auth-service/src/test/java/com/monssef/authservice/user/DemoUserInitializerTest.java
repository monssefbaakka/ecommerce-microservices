package com.monssef.authservice.user;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

// Plain unit test: no Spring context
class DemoUserInitializerTest {

    private final UserRepository repository = mock(UserRepository.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);

    @Test
    void shouldCreateAUser_neverAnAdmin() {
        when(passwordEncoder.encode("demo-password")).thenReturn("hashed");

        new DemoUserInitializer(repository, passwordEncoder, true).run(null);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getEmail()).isEqualTo("demo@example.com");
        assertThat(captor.getValue().getPassword()).isEqualTo("hashed");
        assertThat(captor.getValue().getRole()).isEqualTo(Role.USER);
    }

    @Test
    void shouldNotTouchAnExistingAccount() {
        when(repository.existsByEmailIgnoreCase("demo@example.com")).thenReturn(true);

        new DemoUserInitializer(repository, passwordEncoder, true).run(null);

        verify(repository, never()).save(any());
    }

    @Test
    void shouldDoNothing_whenNotEnabled() {
        new DemoUserInitializer(repository, passwordEncoder, false).run(null);

        verifyNoInteractions(repository, passwordEncoder);
    }
}
