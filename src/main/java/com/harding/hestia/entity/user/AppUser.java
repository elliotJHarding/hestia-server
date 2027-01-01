package com.harding.hestia.entity.user;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import jakarta.persistence.*;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;

@Entity
@Table(indexes = {
        @Index(name = "idx_app_user_email", columnList = "email"),
        @Index(name = "idx_app_user_family_group", columnList = "family_group_uuid")
})
public class AppUser implements UserDetails {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false)
    private String username;

    @Column(nullable = false)
    private boolean enabled;

    private String email;

    @ManyToOne
    private FamilyGroup familyGroup;

    @OneToOne(mappedBy = "user")
    private ChatContext chatContext;

    private PublicDetails publicDetails;

    public AppUser() {
        this.enabled = true;
    }

    public AppUser(GoogleIdToken idToken) {
        GoogleIdToken.Payload payload = idToken.getPayload();

        this.setEmail(payload.getEmail());
        this.setUsername(payload.getSubject());

        this.setPublicDetails(new PublicDetails(
                (String) payload.get("name"),
                (String) payload.get("picture"),
                (String) payload.get("locale"),
                (String) payload.get("family_name"),
                (String) payload.get("given_name"),
                payload.getEmailVerified()
        ));
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getId() {
        return id;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return null;
    }

    @Override
    public String getPassword() {
        return null;
    }

    @Override
    public String getUsername() {
        return this.username;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return this.enabled;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public PublicDetails getPublicDetails() {
        return publicDetails;
    }

    public void setPublicDetails(PublicDetails publicDetails) {
        this.publicDetails = publicDetails;
    }

    /** The name that the household uses: the given name, else the full name, else the email. */
    public String shortName() {
        if (publicDetails == null || publicDetails.getName() == null) {
            return email;
        }
        return publicDetails.getGivenName() == null ? publicDetails.getName() : publicDetails.getGivenName();
    }

    /** True for the given name and for the full name, in any case. */
    public boolean isCalled(String name) {
        String fullName = publicDetails == null ? null : publicDetails.getName();
        return name.strip().equalsIgnoreCase(shortName()) || name.strip().equalsIgnoreCase(fullName);
    }

    public FamilyGroup getFamilyGroup() {
        return familyGroup;
    }

    public void setFamilyGroup(FamilyGroup familyGroup) {
        this.familyGroup = familyGroup;
    }

    public ChatContext getChatContext() {
        return chatContext;
    }

    public void setChatContext(ChatContext chatContext) {
        this.chatContext = chatContext;
    }
}
