package oap.ws.sso;

import oap.storage.mongo.MongoFixture;
import oap.testng.Fixtures;
import oap.testng.SystemTimerFixture;
import oap.testng.TestDirectoryFixture;
import oap.ws.account.testing.AccountFixture;
import org.testng.annotations.Test;

import static oap.http.Http.ContentType.APPLICATION_JSON;
import static oap.http.Http.StatusCode.NOT_FOUND;
import static oap.http.Http.StatusCode.OK;
import static oap.http.test.HttpAsserts.assertGet;
import static oap.http.test.HttpAsserts.assertPost;
import static org.assertj.core.api.Assertions.assertThat;

public class GodModeDisabledWSTest extends Fixtures {
    private final AccountFixture accountFixture;

    public GodModeDisabledWSTest() {
        fixture( new SystemTimerFixture() );
        TestDirectoryFixture testDirectoryFixture = fixture( new TestDirectoryFixture() );
        MongoFixture mongoFixture = fixture( new MongoFixture( "MONGO" ) );
        accountFixture = fixture( new AccountFixture( testDirectoryFixture, mongoFixture ).withGodMode( false ) );
    }

    @Test
    public void disabledByConfiguration() {
        assertThat( accountFixture.godMode().isEnabled() ).isFalse();

        assertGet( accountFixture.httpUrl( "/auth/god-mode/challenge" ) ).hasCode( NOT_FOUND );
        assertPost( accountFixture.httpUrl( "/auth/god-mode" ), "{\"challenge\": \"c\", \"password\": \"p\"}", APPLICATION_JSON )
            .hasCode( NOT_FOUND );
        assertGet( accountFixture.httpUrl( "/admin/god-mode" ) )
            .hasCode( OK )
            .is( r -> assertThat( r.contentString() ).contains( "\"enabled\":false" ) );
    }
}
