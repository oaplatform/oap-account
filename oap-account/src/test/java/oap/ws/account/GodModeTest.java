package oap.ws.account;

import oap.util.Dates;
import org.joda.time.DateTimeUtils;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class GodModeTest {
    private static final long TTL = Dates.m( 10 );

    @BeforeMethod
    public void beforeMethod() {
        Dates.setTimeFixed( 2026, 12, 8, 12, 0 );
    }

    @AfterMethod
    public void afterMethod() {
        DateTimeUtils.setCurrentMillisSystem();
    }

    private static GodMode godMode( int maxChallenges ) {
        return new GodMode( true, "god@localhost", "God", "Mode", Map.of( "SYSTEM", "ADMIN", "DFLT", "ADMIN" ), TTL, maxChallenges );
    }

    @Test
    public void verify() {
        GodMode godMode = godMode( 100 );
        GodMode.Challenge challenge = godMode.challenge();

        assertThat( challenge.id() ).matches( "[0-9a-f]{32}" );
        assertThat( challenge.password() ).hasSize( 24 ).doesNotContainPattern( "[0O1lI]" );
        assertThat( challenge.toString() ).doesNotContain( challenge.password() );
        assertThat( godMode.verify( challenge.id(), challenge.password() ) ).isTrue();
    }

    @Test
    public void wrongPassword() {
        GodMode godMode = godMode( 100 );
        GodMode.Challenge challenge = godMode.challenge();

        assertThat( godMode.verify( challenge.id(), "wrong" ) ).isFalse();
        assertThat( godMode.verify( challenge.id(), null ) ).isFalse();
    }

    @Test
    public void challengeIsOneTime() {
        GodMode godMode = godMode( 100 );
        GodMode.Challenge challenge = godMode.challenge();

        assertThat( godMode.verify( challenge.id(), challenge.password() ) ).isTrue();
        assertThat( godMode.verify( challenge.id(), challenge.password() ) ).isFalse();
    }

    @Test
    public void failedAttemptConsumesChallenge() {
        GodMode godMode = godMode( 100 );
        GodMode.Challenge challenge = godMode.challenge();

        assertThat( godMode.verify( challenge.id(), "wrong" ) ).isFalse();
        assertThat( godMode.verify( challenge.id(), challenge.password() ) ).isFalse();
    }

    @Test
    public void ttl() {
        GodMode godMode = godMode( 100 );

        GodMode.Challenge beforeTtl = godMode.challenge();
        GodMode.Challenge atTtl = godMode.challenge();

        Dates.incFixed( TTL - 1 );
        assertThat( godMode.verify( beforeTtl.id(), beforeTtl.password() ) ).isTrue();

        Dates.incFixed( 1 );
        assertThat( godMode.verify( atTtl.id(), atTtl.password() ) ).isFalse();
    }

    @Test
    public void unknownChallenge() {
        GodMode godMode = godMode( 100 );
        godMode.challenge();

        assertThat( godMode.verify( "unknown", "password" ) ).isFalse();
        assertThat( godMode.verify( null, "password" ) ).isFalse();
    }

    @Test
    public void maxChallenges() {
        GodMode godMode = godMode( 2 );

        GodMode.Challenge first = godMode.challenge();
        GodMode.Challenge second = godMode.challenge();
        GodMode.Challenge third = godMode.challenge();

        assertThat( godMode.pendingChallenges() ).isEqualTo( 2 );
        assertThat( godMode.verify( first.id(), first.password() ) ).isFalse();
        assertThat( godMode.verify( second.id(), second.password() ) ).isTrue();
        assertThat( godMode.verify( third.id(), third.password() ) ).isTrue();
    }

    @Test
    public void expiredChallengesAreRemoved() {
        GodMode godMode = godMode( 100 );
        godMode.challenge();
        godMode.challenge();

        Dates.incFixed( TTL );
        godMode.challenge();

        assertThat( godMode.pendingChallenges() ).isEqualTo( 1 );
    }

    @Test
    public void differentPasswords() {
        GodMode godMode = godMode( 100 );

        GodMode.Challenge first = godMode.challenge();
        GodMode.Challenge second = godMode.challenge();

        assertThat( first.id() ).isNotEqualTo( second.id() );
        assertThat( first.password() ).isNotEqualTo( second.password() );
        assertThat( godMode.verify( first.id(), second.password() ) ).isFalse();
    }

    @Test
    public void user() {
        GodMode godMode = godMode( 100 );

        assertThat( godMode.isGod( "god" ) ).isTrue();
        assertThat( godMode.isGod( "GOD@localhost" ) ).isTrue();
        assertThat( godMode.isGod( "user@localhost" ) ).isFalse();
        assertThat( godMode.isGod( null ) ).isFalse();

        UserData user = godMode.user();
        assertThat( user.getId() ).isEqualTo( "god" );
        assertThat( user.getEmail() ).isEqualTo( "god@localhost" );
        assertThat( user.user.password ).isNull();
        assertThat( user.user.apiKey ).isNull();
        assertThat( user.user.isConfirmed() ).isTrue();
        assertThat( user.getRoles() ).containsExactlyInAnyOrderEntriesOf( Map.of( "SYSTEM", "ADMIN", "DFLT", "ADMIN" ) );
        assertThat( user.getDefaultOrganization() ).contains( "SYSTEM" );

        assertThat( godMode.user( "god@localhost" ) ).containsSame( user );
        assertThat( godMode.user( "other" ) ).isEmpty();

        UserView view = godMode.view();
        assertThat( view.id ).isEqualTo( "god" );
        assertThat( view.email ).isEqualTo( "god@localhost" );
    }

    @Test
    public void incCounter() {
        GodMode godMode = godMode( 100 );
        long counter = godMode.user().getCounter();

        godMode.incCounter();

        assertThat( godMode.user().getCounter() ).isEqualTo( counter + 1 );
    }

    @Test
    public void disable() {
        GodMode godMode = godMode( 100 );
        GodMode.Challenge challenge = godMode.challenge();
        long counter = godMode.user().getCounter();

        godMode.setEnabled( false );

        assertThat( godMode.isEnabled() ).isFalse();
        assertThatThrownBy( godMode::challenge ).isInstanceOf( IllegalStateException.class );
        assertThat( godMode.verify( challenge.id(), challenge.password() ) ).isFalse();
        assertThat( godMode.pendingChallenges() ).isZero();
        assertThat( godMode.user( "god" ) ).isEmpty();
        assertThat( godMode.user().getCounter() ).isNotEqualTo( counter );
        assertThat( godMode.isGod( "god" ) ).isTrue();

        godMode.setEnabled( true );

        GodMode.Challenge newChallenge = godMode.challenge();
        assertThat( godMode.verify( newChallenge.id(), newChallenge.password() ) ).isTrue();
        assertThat( godMode.user( "god" ) ).isPresent();
    }

    @Test
    public void disabledOnStart() {
        GodMode godMode = new GodMode( false, "god@localhost", "God", "Mode", Map.of( "DFLT", "ADMIN" ), TTL, 100 );

        assertThat( godMode.isEnabled() ).isFalse();
        assertThatThrownBy( godMode::challenge ).isInstanceOf( IllegalStateException.class );
        assertThat( godMode.user().getDefaultOrganization() ).contains( "DFLT" );
    }
}
