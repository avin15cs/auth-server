package io.github.avin15cs.authserver.security;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

@JsonIgnoreProperties({"password", "accountNonExpired", "accountNonLocked", "credentialsNonExpired"})
public record LocalUserPrincipal(
        UUID userId,
        String username,
        String password,
        boolean enabled,
        List<GrantedAuthority> authorities) implements UserDetails {

    public LocalUserPrincipal {
        authorities = List.copyOf(authorities);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof LocalUserPrincipal principal && userId.equals(principal.userId);
    }

    @Override
    public int hashCode() {
        return userId.hashCode();
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public String getPassword() {
        return password;
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }
}
