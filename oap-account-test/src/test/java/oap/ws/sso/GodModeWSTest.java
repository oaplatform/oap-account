package oap.ws.sso;

import oap.http.Http;
import oap.http.client.OapHttpClient;
import oap.json.Binder;
import oap.ws.account.GodMode;
import oap.ws.sso.interceptor.ThrottleLoginInterceptor;
import org.eclipse.jetty.client.HttpClient;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.util.Map;

import static oap.http.Http.ContentType.APPLICATION_JSON;
import static oap.http.Http.StatusCode.NOT_FOUND;
import static oap.http.Http.StatusCode.OK;
import static oap.http.Http.StatusCode.UNAUTHORIZED;
import static oap.http.test.HttpAsserts.assertGet;
import static oap.http.test.HttpAsserts.assertPost;
import static oap.ws.account.testing.AbstractAccountFixture.DEFAULT_ADMIN_EMAIL;
import static oap.ws.account.testing.AbstractAccountFixture.DEFAULT_ORGANIZATION_ID;
import static oap.ws.account.testing.AbstractAccountFixture.DEFAULT_PASSWORD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class GodModeWSTest extends IntegratedTest {
    @BeforeMethod
    public void beforeMethod() {
        accountFixture.service( "oap-ws-sso-api", ThrottleLoginInterceptor.class ).delay = -1;
        accountFixture.godMode().setEnabled( true );
    }

    private GodMode godMode() {
        return accountFixture.godMode();
    }

    private static String credentials( String challenge, String password ) {
        return "{\"challenge\": \"" + challenge + "\", \"password\": \"" + password + "\"}";
    }

    @SuppressWarnings( "unchecked" )
    private String loginAsGod( HttpClient client ) {
        GodMode.Challenge challenge = godMode().challenge();
        String[] accessToken = new String[1];
        assertPost( client, httpUrl( "/auth/god-mode" ), credentials( challenge.id(), challenge.password() ), APPLICATION_JSON, Map.of() )
            .hasCode( OK )
            .satisfies( resp -> {
                Map<String, Object> response = Binder.json.unmarshal( Map.class, resp.contentString() );
                accessToken[0] = ( String ) response.get( "accessToken" );
            } );

        assertThat( accessToken[0] ).isNotNull();
        return accessToken[0];
    }

    @Test
    @SuppressWarnings( "unchecked" )
    public void challengeDoesNotContainPassword() {
        assertGet( httpUrl( "/auth/god-mode/challenge" ) )
            .hasCode( OK )
            .satisfies( resp -> {
                Map<String, Object> response = Binder.json.unmarshal( Map.class, resp.contentString() );
                assertThat( response ).containsOnlyKeys( "challenge" );
                assertThat( ( String ) response.get( "challenge" ) ).matches( "[0-9a-f]{32}" );
            } );
    }

    @Test
    @SuppressWarnings( "unchecked" )
    public void challengeLoginWhoami() {
        String[] challenge = new String[1];
        assertGet( httpUrl( "/auth/god-mode/challenge" ) )
            .hasCode( OK )
            .satisfies( resp -> challenge[0] = ( String ) Binder.json.unmarshal( Map.class, resp.contentString() ).get( "challenge" ) );

        // the password is written to the server log only, a wrong one is rejected
        assertPost( httpUrl( "/auth/god-mode" ), credentials( challenge[0], "wrong" ), APPLICATION_JSON )
            .hasCode( UNAUTHORIZED )
            .hasReason( "God mode challenge or password is invalid" );

        accountFixture.assertGodModeLogin();

        assertGet( httpUrl( "/auth/whoami" ) )
            .hasCode( OK )
            .is( r -> assertThat( r.contentString() )
                .contains( "\"id\":\"god\"" )
                .contains( "\"email\":\"god@localhost\"" ) );
    }

    @Test
    public void godPerformsSystemAction() {
        accountFixture.assertGodModeLogin();

        assertPost( httpUrl( "/organizations" ), """
            {
              "name": "god-org",
              "description": "description",
              "contactName": "my name",
              "contactEmail": "myemail@test.com"
            }""", APPLICATION_JSON )
            .hasCode( OK );

        assertThat( accountFixture.organizationStorage().select().filter( o -> "god-org".equals( o.organization.name ) ) ).hasSize( 1 );
    }

    @Test
    public void wrongPassword() {
        GodMode.Challenge challenge = godMode().challenge();

        assertPost( httpUrl( "/auth/god-mode" ), credentials( challenge.id(), "wrong" ), APPLICATION_JSON )
            .hasCode( UNAUTHORIZED );
        // one-time: the correct password does not work after a failed attempt
        assertPost( httpUrl( "/auth/god-mode" ), credentials( challenge.id(), challenge.password() ), APPLICATION_JSON )
            .hasCode( UNAUTHORIZED );
        assertGet( httpUrl( "/auth/whoami" ) ).hasCode( UNAUTHORIZED );
    }

    @Test
    public void reusedChallenge() {
        GodMode.Challenge challenge = godMode().challenge();

        assertPost( httpUrl( "/auth/god-mode" ), credentials( challenge.id(), challenge.password() ), APPLICATION_JSON )
            .hasCode( OK );
        assertPost( httpUrl( "/auth/god-mode" ), credentials( challenge.id(), challenge.password() ), APPLICATION_JSON )
            .hasCode( UNAUTHORIZED );
    }

    @Test
    public void unknownChallenge() {
        assertPost( httpUrl( "/auth/god-mode" ), credentials( "unknown", "password" ), APPLICATION_JSON )
            .hasCode( UNAUTHORIZED );
    }

    @Test
    public void passwordLoginIsNotAllowed() {
        assertPost( httpUrl( "/auth/login" ), "{\"email\": \"god@localhost\", \"password\": \"\"}", APPLICATION_JSON )
            .hasCode( UNAUTHORIZED );
        assertPost( httpUrl( "/auth/login" ), "{\"email\": \"god\", \"password\": \"Xenoss123\"}", APPLICATION_JSON )
            .hasCode( UNAUTHORIZED );
    }

    @Test
    public void logoutInvalidatesToken() throws Exception {
        try( HttpClient client = OapHttpClient.customHttpClient().build();
             HttpClient other = OapHttpClient.customHttpClient().build() ) {
            String accessToken = loginAsGod( client );
            assertGet( client, httpUrl( "/auth/whoami" ), Map.of(), Map.of() ).isOk();

            assertGet( client, httpUrl( "/auth/logout" ), Map.of(), Map.of() ).hasCode( Http.StatusCode.NO_CONTENT );

            assertGet( other, httpUrl( "/auth/whoami" ), Map.of(), Map.of( "Cookie", SSO.AUTHENTICATION_KEY + "=" + accessToken ) )
                .hasCode( UNAUTHORIZED );
        }
    }

    @Test
    public void newLoginInvalidatesOldToken() throws Exception {
        try( HttpClient client1 = OapHttpClient.customHttpClient().build();
             HttpClient client2 = OapHttpClient.customHttpClient().build() ) {
            loginAsGod( client1 );
            assertGet( client1, httpUrl( "/auth/whoami" ), Map.of(), Map.of() ).isOk();

            loginAsGod( client2 );

            assertGet( client1, httpUrl( "/auth/whoami" ), Map.of(), Map.of() ).hasCode( UNAUTHORIZED );
            assertGet( client2, httpUrl( "/auth/whoami" ), Map.of(), Map.of() ).isOk();
        }
    }

    @Test
    @SuppressWarnings( "unchecked" )
    public void refresh() {
        accountFixture.assertGodModeLogin();

        assertGet( httpUrl( "/refresh" ) )
            .hasCode( OK )
            .satisfies( resp -> {
                Map<String, Object> response = Binder.json.unmarshal( Map.class, resp.contentString() );
                assertThat( response ).containsKeys( "accessToken", "refreshToken" );
                assertThat( tokenExtractor().decodeJWT( ( String ) response.get( "accessToken" ) ).getUserId() ).isEqualTo( "god" );
            } );

        assertGet( httpUrl( "/auth/whoami" ) )
            .hasCode( OK )
            .is( r -> assertThat( r.contentString() ).contains( "\"email\":\"god@localhost\"" ) );
    }

    @Test
    public void godIsVirtual() {
        accountFixture.assertGodModeLogin();

        assertThat( accountFixture.userStorage().get( "god" ) ).isEmpty();
        assertThat( accountFixture.userStorage().get( "god@localhost" ) ).isEmpty();

        assertGet( httpUrl( "/organizations/" + DEFAULT_ORGANIZATION_ID + "/users" ) )
            .hasCode( OK )
            .is( r -> assertThat( r.contentString() )
                .doesNotContain( "god@localhost" )
                .contains( DEFAULT_ADMIN_EMAIL ) );
    }

    @Test
    public void godEmailIsReserved() {
        assertThatThrownBy( () -> addUser( "god@localhost", "pass", Map.of( DEFAULT_ORGANIZATION_ID, "ADMIN" ) ) )
            .isInstanceOf( IllegalArgumentException.class )
            .hasMessageContaining( "reserved" );
    }

    @Test
    public void disableAtRuntime() {
        accountFixture.assertGodModeLogin();
        assertGet( httpUrl( "/auth/whoami" ) ).hasCode( OK );

        assertPost( httpUrl( "/admin/god-mode/disable" ), "", APPLICATION_JSON )
            .hasCode( OK )
            .is( r -> assertThat( r.contentString() ).contains( "\"enabled\":false" ) );

        assertGet( httpUrl( "/auth/whoami" ) ).hasCode( UNAUTHORIZED );
        assertGet( httpUrl( "/refresh" ) ).hasCode( UNAUTHORIZED );
        assertGet( httpUrl( "/auth/god-mode/challenge" ) ).hasCode( NOT_FOUND );
        assertPost( httpUrl( "/auth/god-mode" ), credentials( "unknown", "password" ), APPLICATION_JSON )
            .hasCode( NOT_FOUND );
        assertGet( httpUrl( "/admin/god-mode" ) )
            .hasCode( OK )
            .is( r -> assertThat( r.contentString() ).contains( "\"enabled\":false" ) );

        // the regular admin still works
        assertLogin( DEFAULT_ADMIN_EMAIL, DEFAULT_PASSWORD );

        assertPost( httpUrl( "/admin/god-mode/enable" ), "", APPLICATION_JSON )
            .hasCode( OK )
            .is( r -> assertThat( r.contentString() ).contains( "\"enabled\":true" ) );

        accountFixture.assertGodModeLogin();
        assertGet( httpUrl( "/auth/whoami" ) )
            .hasCode( OK )
            .is( r -> assertThat( r.contentString() ).contains( "\"email\":\"god@localhost\"" ) );
    }
}
