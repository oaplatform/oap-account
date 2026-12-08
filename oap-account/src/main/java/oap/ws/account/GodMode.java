/*
 * Copyright (c) Xenoss
 * Unauthorized copying of this file, via any medium is strictly prohibited
 * Proprietary and confidential
 */

package oap.ws.account;

import lombok.extern.slf4j.Slf4j;
import org.joda.time.DateTime;
import org.joda.time.DateTimeUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import static oap.ws.sso.WsSecurity.SYSTEM;
import static org.joda.time.DateTimeZone.UTC;

/**
 * Break-glass "god mode": a virtual super admin that does not exist in the user storage.
 * <p>
 * Every {@link #challenge()} creates a one-time challenge. Its id is returned to the caller (WS), its password is
 * written to the server log only. {@link #verify(String, String)} checks the pair once; after success the caller issues
 * tokens for {@link #user()}.
 * <p>
 * God mode can be switched on/off at runtime ({@link #setEnabled(boolean)}). Disabling it drops all pending challenges
 * and invalidates every issued god token. The god email stays reserved in the user storage regardless of the state.
 */
@Slf4j
public class GodMode {
    public static final String GOD_ID = "god";
    public static final String DEFAULT_EMAIL = "god@localhost";
    public static final long DEFAULT_CHALLENGE_TTL = 10 * 60 * 1000L;
    public static final int DEFAULT_MAX_CHALLENGES = 100;

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final char[] PASSWORD_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789".toCharArray();
    private static final int PASSWORD_LENGTH = 24;
    private static final int CHALLENGE_ID_BYTES = 16;

    public final String email;
    public final long challengeTtl;
    public final int maxChallenges;

    private final SecureRandom random = new SecureRandom();
    private final byte[] processKey = new byte[32];
    private final LinkedHashMap<String, Entry> challenges = new LinkedHashMap<>();
    private final UserData user;
    private final long created;
    private volatile long modified;
    private volatile boolean enabled;

    /**
     * @param enabled       god mode is available (can be changed at runtime, see {@link #setEnabled(boolean)})
     * @param email         email of the virtual user (reserved, cannot be registered)
     * @param firstName     first name of the virtual user
     * @param lastName      last name of the virtual user
     * @param roles         roles of the virtual user ( organizationId -> role )
     * @param challengeTtl  challenge lifetime, ms
     * @param maxChallenges max number of pending challenges, the oldest one is evicted
     */
    public GodMode( boolean enabled, String email, String firstName, String lastName, Map<String, String> roles,
                    long challengeTtl, int maxChallenges ) {
        if( roles == null || roles.isEmpty() ) {
            throw new IllegalArgumentException( "god mode roles are empty" );
        }

        this.enabled = enabled;
        this.email = email.toLowerCase();
        this.challengeTtl = challengeTtl;
        this.maxChallenges = Math.max( 1, maxChallenges );

        random.nextBytes( processKey );

        User godUser = new User( GOD_ID, this.email, firstName, lastName, null, true );
        godUser.apiKey = null;
        godUser.secretKey = null;
        godUser.counter = random.nextLong();
        LinkedHashMap<String, String> godRoles = new LinkedHashMap<>( roles );
        godUser.defaultOrganization = godRoles.containsKey( SYSTEM ) ? SYSTEM : godRoles.keySet().iterator().next();

        this.user = new UserData( godUser, godRoles );
        this.created = DateTimeUtils.currentTimeMillis();
        this.modified = created;

        log.info( "god mode enabled {} email {} roles {} challengeTtl {} maxChallenges {}",
            enabled, this.email, godRoles, challengeTtl, this.maxChallenges );
    }

    public GodMode() {
        this( true, DEFAULT_EMAIL, "God", "Mode", Map.of( SYSTEM, Roles.ADMIN, "DFLT", Roles.ADMIN ),
            DEFAULT_CHALLENGE_TTL, DEFAULT_MAX_CHALLENGES );
    }

    public boolean isEnabled() {
        return enabled;
    }

    public synchronized void setEnabled( boolean enabled ) {
        if( this.enabled == enabled ) {
            return;
        }

        this.enabled = enabled;
        if( !enabled ) {
            challenges.clear();
            incCounter();
        }

        log.warn( "god mode {}", enabled ? "enabled" : "disabled" );
    }

    /**
     * @return a new one-time challenge. The password is also written to the server log (WARN).
     * @throws IllegalStateException if god mode is disabled
     */
    public synchronized Challenge challenge() {
        if( !enabled ) {
            throw new IllegalStateException( "god mode is disabled" );
        }

        long now = DateTimeUtils.currentTimeMillis();
        removeExpired( now );
        while( challenges.size() >= maxChallenges ) {
            Iterator<String> iterator = challenges.keySet().iterator();
            iterator.next();
            iterator.remove();
        }

        byte[] idBytes = new byte[CHALLENGE_ID_BYTES];
        random.nextBytes( idBytes );
        String id = HexFormat.of().formatHex( idBytes );

        char[] passwordChars = new char[PASSWORD_LENGTH];
        for( int i = 0; i < passwordChars.length; i++ ) {
            passwordChars[i] = PASSWORD_ALPHABET[random.nextInt( PASSWORD_ALPHABET.length )];
        }
        String password = new String( passwordChars );

        challenges.put( id, new Entry( hmac( password ), now + challengeTtl ) );

        log.warn( "god mode challenge {}: password {}", id, password );

        return new Challenge( id, password );
    }

    /**
     * The challenge is consumed by the first attempt, successful or not.
     */
    public synchronized boolean verify( String challenge, String password ) {
        if( challenge == null ) {
            log.warn( "god mode verify: challenge is empty" );
            return false;
        }

        Entry entry = challenges.remove( challenge );

        boolean result;
        if( !enabled ) {
            log.warn( "god mode verify {}: disabled", challenge );
            result = false;
        } else if( entry == null ) {
            log.warn( "god mode verify {}: unknown challenge", challenge );
            result = false;
        } else if( entry.expiresAt <= DateTimeUtils.currentTimeMillis() ) {
            log.warn( "god mode verify {}: expired", challenge );
            result = false;
        } else {
            result = password != null && MessageDigest.isEqual( entry.hmac, hmac( password ) );
            log.warn( "god mode verify {}: {}", challenge, result ? "success" : "wrong password" );
        }

        return result;
    }

    /**
     * Enabled state is ignored: the god id/email is always reserved.
     */
    public boolean isGod( String idOrEmail ) {
        return idOrEmail != null && ( GOD_ID.equalsIgnoreCase( idOrEmail ) || email.equalsIgnoreCase( idOrEmail ) );
    }

    /**
     * @return the virtual user if {@code idOrEmail} is god and god mode is enabled
     */
    public Optional<UserData> user( String idOrEmail ) {
        return enabled && isGod( idOrEmail ) ? Optional.of( user ) : Optional.empty();
    }

    public UserData user() {
        return user;
    }

    public UserView view() {
        return Users.userDataToView( user, created, modified );
    }

    public synchronized void incCounter() {
        user.incCounter();
        modified = DateTimeUtils.currentTimeMillis();
    }

    public void touch() {
        DateTime now = new DateTime( UTC );
        user.lastAccess = now;
        user.lastLogin = now;
    }

    synchronized int pendingChallenges() {
        return challenges.size();
    }

    private void removeExpired( long now ) {
        challenges.values().removeIf( e -> e.expiresAt <= now );
    }

    private byte[] hmac( String password ) {
        try {
            Mac mac = Mac.getInstance( HMAC_ALGORITHM );
            mac.init( new SecretKeySpec( processKey, HMAC_ALGORITHM ) );
            return mac.doFinal( password.getBytes( StandardCharsets.UTF_8 ) );
        } catch( GeneralSecurityException e ) {
            throw new IllegalStateException( e );
        }
    }

    public static final class Challenge {
        private final String id;
        private final String password;

        public Challenge( String id, String password ) {
            this.id = id;
            this.password = password;
        }

        public String id() {
            return id;
        }

        public String password() {
            return password;
        }

        @Override
        public String toString() {
            return "Challenge[id=" + id + "]";
        }
    }

    private static final class Entry {
        private final byte[] hmac;
        private final long expiresAt;

        private Entry( byte[] hmac, long expiresAt ) {
            this.hmac = hmac;
            this.expiresAt = expiresAt;
        }
    }
}
