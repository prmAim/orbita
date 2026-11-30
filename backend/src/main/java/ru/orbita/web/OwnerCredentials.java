package ru.orbita.web;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OwnerCredentials implements UserDetailsService {
  private final OwnerCredentialRepository repository;
  private final PasswordEncoder encoder;

  public OwnerCredentials(OwnerCredentialRepository repository, PasswordEncoder encoder) {
    this.repository = repository;
    this.encoder = encoder;
  }

  @Override
  public UserDetails loadUserByUsername(String username) {
    if (!username.equals("owner")) throw new UsernameNotFoundException("Доступ закрыт");
    return repository.findConfigured().stream()
        .map(c -> new Owner(c.hash(), c.generation()))
        .findFirst()
        .orElseThrow(() -> new UsernameNotFoundException("Пароль не установлен"));
  }

  public long generation() {
    return repository.generation();
  }

  @Transactional
  public void lock() {
    repository.lock();
    notifyRevocation();
  }

  @Transactional
  public void replace(char[] password) {
    String value = new String(password);
    int bytes = value.getBytes(StandardCharsets.UTF_8).length;
    if (value.length() < 12 || bytes > 72)
      throw new IllegalArgumentException("Пароль: от 12 символов до 72 байт UTF-8");
    repository.replace(encoder.encode(value));
    notifyRevocation();
  }

  private void notifyRevocation() {
    repository.notifyRevocation(generation());
  }

  public record Owner(String hash, long generation) implements UserDetails {
    @Override
    public String toString() {
      return "Owner[generation=" + generation + "]";
    }

    @Override
    public String getUsername() {
      return "owner";
    }

    @Override
    public String getPassword() {
      return hash;
    }

    @Override
    public List<? extends GrantedAuthority> getAuthorities() {
      return List.of(new SimpleGrantedAuthority("ROLE_OWNER"));
    }
  }
}
