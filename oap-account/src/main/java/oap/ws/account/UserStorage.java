/*
 * Copyright (c) Xenoss
 * Unauthorized copying of this file, via any medium is strictly prohibited
 * Proprietary and confidential
 */

package oap.ws.account;

import lombok.extern.slf4j.Slf4j;
import oap.id.Identifier;
import oap.storage.MemoryStorage;
import oap.storage.Metadata;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import javax.annotation.Nonnull;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import static oap.storage.Storage.Lock.SERIALIZED;

@Slf4j
public class UserStorage extends MemoryStorage<String, UserData> implements UserService {
    private final GodMode godMode;
    private final PasswordHasher passwordHasher;

    /**
     * @param godMode        the god mode user id/email is reserved: it cannot be stored
     * @param passwordHasher hashes and verifies {@link User#password}
     */
    public UserStorage( int transactionLogSize, GodMode godMode, PasswordHasher passwordHasher ) {
        super( Identifier.<UserData>forId( u -> u.user.id, ( o, id ) -> o.user.id = id )
            .suggestion( u -> u.user.email )
            .options( Identifier.Option.COMPACT )
            .build(), SERIALIZED, transactionLogSize );

        this.godMode = Objects.requireNonNull( godMode );
        this.passwordHasher = Objects.requireNonNull( passwordHasher );
    }

    /**
     * @return {@code null} for {@code null}, otherwise a new hash of the password
     */
    public String hashPassword( @Nullable String password ) {
        return password != null ? passwordHasher.hash( password ) : null;
    }

    /**
     * Password check of a not banned, confirmed user. After a successful check a hash that
     * {@link PasswordHasher#needsRehash(String) needs rehash} (legacy algorithm, outdated parameters)
     * is replaced with a new one.
     */
    public Optional<UserData> authenticate( String idOrEmail, String password ) {
        Optional<UserData> authenticated = get( idOrEmail ).filter( u -> u.authenticate( password, passwordHasher ) );

        authenticated
            .filter( u -> passwordHasher.needsRehash( u.user.password ) )
            .ifPresent( u -> {
                String hash = passwordHasher.hash( password );
                update( u.getId(), user -> {
                    user.user.password = hash;
                    return user;
                }, u.getEmail() );
                log.info( "password of user {} rehashed", u.getId() );
            } );

        return authenticated.flatMap( u -> get( u.getId() ) );
    }

    public Optional<Metadata<UserData>> addAccountToUser( String idOrEmail, String organizationId, String accountId, String changedBy ) {
        log.debug( "add account: {} to user: {} in organization: {}", accountId, idOrEmail, organizationId );

        update( idOrEmail, u -> u.addAccount( organizationId, accountId ), changedBy );

        return getMetadata( idOrEmail );
    }

    public Optional<Metadata<UserData>> removeAccountFromUser( String idOrEmail, String organizationId, String accountId, String changedBy ) {
        log.debug( "remove account: {} from user: {} in organization: {}", accountId, idOrEmail, organizationId );

        update( idOrEmail, u -> u.removeAccount( organizationId, accountId ), changedBy );

        return getMetadata( idOrEmail );
    }

    public List<Metadata<UserData>> getUsers( String organizationId ) {
        return selectMetadata()
            .filter( u -> u.object.belongsToOrganization( organizationId ) )
            .toList();
    }

    public Metadata<UserData> createUser( User user, Map<String, String> roles, String changedBy ) {
        log.debug( "createUser user {} roles {}", user, roles );
        user.email = StringUtils.toRootLowerCase( user.email );

        checkReserved( user.email );

        Metadata<UserData> metadata = getMetadataNullable( user.email );

        if( metadata != null && metadata.object.getEmail().equals( user.email ) ) {
            throw new IllegalArgumentException( "user: " + user.email + " is already registered" );
        }

        user.password = hashPassword( user.password );
        store( new UserData( user, roles ), changedBy );

        return getMetadata( user.id ).orElseThrow();
    }

    public Optional<Metadata<UserData>> updateUser( String idOrEmail, Consumer<User> update, String changedBy ) {
        log.debug( "updateUser id/email {}", idOrEmail );

        update( idOrEmail, u -> {
            update.accept( u.user );
            return u;
        }, changedBy );

        return getMetadata( idOrEmail );
    }

    public Optional<Metadata<UserData>> addOrganizationToUser( String idOrEmail, String organizationId, String role, String changedBy ) {
        update( idOrEmail, u -> u.addOrganization( organizationId, role ), changedBy );

        return getMetadata( idOrEmail );
    }

    public Optional<Metadata<UserData>> removeUserFromOrganization( String idOrEmail, String organizationId, String changedBy ) {
        update( idOrEmail, u -> u.removeOrganization( organizationId ), changedBy );

        return getMetadata( idOrEmail );
    }

    public Optional<Metadata<UserData>> assignRole( String idOrEmail, String organizationId, String role, String changedBy ) {
        log.debug( "assign role: {} to user: {} in organization: {}", role, idOrEmail, organizationId );
        update( idOrEmail, u -> u.assignRole( organizationId, role ), changedBy );

        return getMetadata( idOrEmail );
    }

    public Optional<Metadata<UserData>> passwd( String idOrEmail, String password, String changedBy ) {
        String hash = hashPassword( password );
        update( idOrEmail, user -> {
            user.user.password = hash;
            return user;
        }, changedBy );

        return getMetadata( idOrEmail );
    }

    public Optional<Metadata<UserData>> ban( String idOrEmail, boolean banStatus, String changedBy ) {
        log.debug( ( banStatus ? "ban" : "unban" ) + " user " + idOrEmail );
        update( idOrEmail, user -> user.ban( banStatus ), changedBy );

        return getMetadata( idOrEmail );
    }

    public Optional<UserData> refreshApikey( String idOrEmail, String changedBy ) {
        log.debug( "refresh apikey to user: {}", idOrEmail );

        return update( idOrEmail, UserData::refreshApikey, changedBy );
    }

    public Optional<UserData> confirm( String idOrEmail, String changedBy ) {
        log.debug( "confirming: {}", idOrEmail );
        return update( idOrEmail, user -> user.confirm( true ), changedBy );
    }

    @Override
    public Optional<Metadata<UserData>> getMetadata( @Nonnull String idOrEmail ) {
        return Optional.ofNullable( getMetadataNullable( idOrEmail ) );
    }

    @Override
    public List<UserInfo> getInfo( String... idOrEmails ) {
        ArrayList<UserInfo> list = new ArrayList<>();

        for( String idOrEmail : idOrEmails ) {
            get( idOrEmail )
                .ifPresentOrElse(
                    u -> {
                        list.add( new UserInfo( u.getId(), u.getEmail(), u.user.firstName, u.user.lastName ) );
                    },
                    () -> list.add( new UserInfo( idOrEmail, idOrEmail, null, null ) ) );
        }

        return list;
    }


    @Override
    public @Nullable Metadata<UserData> getMetadataNullable( @NonNull String idOrEmail ) {
        Metadata<UserData> metadataNullable = super.getMetadataNullable( idOrEmail );

        if( metadataNullable != null ) {
            return metadataNullable;
        }

        for( Metadata<UserData> userMetadata : listMetadata() ) {
            if( userMetadata.object.getEmail().equalsIgnoreCase( idOrEmail ) ) {
                return userMetadata;
            }
        }

        return null;
    }

    public Optional<UserData> get( @Nonnull String idOrEmail ) {
        return getMetadata( idOrEmail ).map( metadata -> metadata.object );
    }

    public Optional<UserData> update( @Nonnull String idOrEmail, @Nonnull Function<UserData, UserData> update, String modifiedBy ) {
        Metadata<UserData> metadataNullable = getMetadataNullable( idOrEmail );

        if( metadataNullable == null ) {
            return super.update( idOrEmail, update, modifiedBy );
        }

        return super.update( metadataNullable.object.getId(), update, modifiedBy );
    }

    public UserData update( String idOrEmail, @Nonnull Function<UserData, UserData> update, @Nonnull Supplier<UserData> init, String modifiedBy ) {
        Metadata<UserData> metadataNullable = getMetadataNullable( idOrEmail );

        if( metadataNullable == null ) {
            return super.update( idOrEmail, update, init, modifiedBy );
        }

        return super.update( metadataNullable.object.getId(), update, init, modifiedBy );
    }

    public Optional<Metadata<UserData>> deleteMetadata( @Nonnull String idOrEmail ) {
        Metadata<UserData> metadataNullable = getMetadataNullable( idOrEmail );

        if( metadataNullable == null ) {
            return super.deleteMetadata( idOrEmail );
        }

        return super.deleteMetadata( metadataNullable.object.getId() );
    }

    public Optional<UserData> delete( @Nonnull String idOrEmail ) {
        return deleteMetadata( idOrEmail ).map( m -> m.object );
    }

    @Override
    public UserData store( @Nonnull UserData userData, String modifiedBy ) throws EmailDuplicateException {
        checkReserved( userData.getEmail() );
        if( userData.getId() != null ) {
            checkReserved( userData.getId() );
        }

        if( userData.getId() == null ) {
            UserData existUserData = select()
                .filter( ud -> ud.getEmail().equalsIgnoreCase( userData.getEmail() ) )
                .findAny()
                .orElse( null );
            if( existUserData != null ) {
                throw new EmailDuplicateException( existUserData.getId(), userData.getEmail() );
            }
        }

        return super.store( userData, modifiedBy );
    }

    private void checkReserved( String idOrEmail ) {
        if( godMode.isGod( idOrEmail ) ) {
            throw new IllegalArgumentException( "user: " + idOrEmail + " is reserved" );
        }
    }
}
