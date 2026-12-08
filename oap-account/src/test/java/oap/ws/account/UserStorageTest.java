package oap.ws.account;

import oap.storage.Storage;
import org.testng.annotations.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class UserStorageTest {
    @Test
    public void testGetInfo() {
        UserStorage userStorage = new UserStorage( 100, new GodMode() );
        userStorage.store( new UserData( new User( null, "test@email", "fn", "ln" ) ), Storage.MODIFIED_BY_SYSTEM );

        assertThat( userStorage.getInfo( "test@email", "unknown" ) )
            .containsExactly(
                new UserService.UserInfo( "TSTML", "test@email", "fn", "ln" ),
                new UserService.UserInfo( "unknown", "unknown", null, null ) );
    }

    @Test
    public void godEmailIsReserved() {
        GodMode godMode = new GodMode();
        godMode.setEnabled( false );
        UserStorage userStorage = new UserStorage( 100, godMode );

        assertThatThrownBy( () -> userStorage.createUser( new User( null, "GOD@localhost", "fn", "ln", "pass", true ), Map.of( "DFLT", "USER" ), Storage.MODIFIED_BY_SYSTEM ) )
            .isInstanceOf( IllegalArgumentException.class )
            .hasMessageContaining( "reserved" );
        assertThatThrownBy( () -> userStorage.store( new UserData( new User( null, GodMode.DEFAULT_EMAIL ) ), Storage.MODIFIED_BY_SYSTEM ) )
            .isInstanceOf( IllegalArgumentException.class );
        assertThatThrownBy( () -> userStorage.store( new UserData( new User( GodMode.GOD_ID, "other@localhost" ) ), Storage.MODIFIED_BY_SYSTEM ) )
            .isInstanceOf( IllegalArgumentException.class );

        assertThat( userStorage.list() ).isEmpty();
    }
}
