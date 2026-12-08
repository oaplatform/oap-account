package oap.ws.account;

import lombok.extern.slf4j.Slf4j;
import oap.storage.Metadata;
import oap.util.Result;
import oap.ws.SessionManager;
import oap.ws.sso.Authentication;
import oap.ws.sso.AuthenticationFailure;
import oap.ws.sso.JWTExtractor;
import oap.ws.sso.JwtToken;
import oap.ws.sso.JwtTokenGenerator;
import oap.ws.sso.SSO;
import oap.ws.sso.SecurityRoles;
import oap.ws.sso.User;
import oap.ws.sso.UserWithCookies;
import oap.ws.sso.WsSecurity;
import org.apache.commons.lang3.StringUtils;
import org.joda.time.DateTime;

import java.util.Optional;

import static oap.ws.account.utils.TfaUtils.getTOTPCode;
import static oap.ws.sso.AuthenticationFailure.TFA_REQUIRED;
import static oap.ws.sso.AuthenticationFailure.UNAUTHENTICATED;
import static oap.ws.sso.AuthenticationFailure.WRONG_TFA_CODE;
import static org.joda.time.DateTimeZone.UTC;

@Slf4j
public class DefaultUserProvider implements oap.ws.sso.UserProvider {
    private final UserStorage userStorage;
    private final GodMode godMode;
    private final JWTExtractor jwtExtractor;
    private final JwtTokenGenerator jwtTokenGenerator;
    private final SessionManager sessionManager;
    private final SecurityRoles roles;
    private final boolean useOrganizationLogin;

    public DefaultUserProvider( UserStorage userStorage, GodMode godMode,
                                JWTExtractor jwtExtractor, JwtTokenGenerator jwtTokenGenerator,
                                SessionManager sessionManager,
                                SecurityRoles roles, boolean useOrganizationLogin ) {
        this.userStorage = userStorage;
        this.godMode = godMode;
        this.jwtExtractor = jwtExtractor;
        this.jwtTokenGenerator = jwtTokenGenerator;
        this.sessionManager = sessionManager;
        this.roles = roles;
        this.useOrganizationLogin = useOrganizationLogin;
    }

    @Override
    public Optional<? extends User> getUser( String email ) {
        return findUser( email );
    }

    private Optional<UserData> findUser( String idOrEmail ) {
        Optional<UserData> god = godMode.user( idOrEmail );
        if( god.isPresent() ) {
            return god;
        }

        return userStorage.get( idOrEmail );
    }

    @Override
    public Result<UserWithCookies, String> getAuthenticatedByAccessToken( Optional<String> accessToken, Optional<String> refreshToken,
                                                                          Optional<String> sessionUserIdOrEmail,
                                                                          SecurityRoles clientRoles, String realm, String... wssPermissions ) {
        String organization = null;
        String idOrEmail = null;

        Optional<SSO.Tokens> responseAccessCookie = Optional.empty();

        JwtToken jwtToken = null;
        if( accessToken.isPresent() || refreshToken.isPresent() ) {
            String token = "";

            JWTExtractor.TokenStatus tokenStatus;
            if( accessToken.isPresent() ) {
                token = JWTExtractor.extractBearerToken( accessToken.get() );
                tokenStatus = jwtExtractor.verifyToken( token );
            } else {
                log.trace( "accessToken = null" );
                tokenStatus = JWTExtractor.TokenStatus.EXPIRED;
            }

            log.trace( "access token status {}", tokenStatus );

            if( tokenStatus == JWTExtractor.TokenStatus.EXPIRED ) {
                if( refreshToken.isPresent() ) {
                    String rt = JWTExtractor.extractBearerToken( refreshToken.get() );
                    JWTExtractor.TokenStatus refreshTokenStatus = jwtExtractor.verifyToken( rt );

                    log.trace( "refresh token status {}", tokenStatus );

                    if( refreshTokenStatus == JWTExtractor.TokenStatus.VALID ) {
                        JwtToken jwtRefreshToken = jwtExtractor.decodeJWT( rt );
                        String userId = jwtRefreshToken.getUserId();
                        UserData currentUser;
                        UserView currentUserView;
                        if( godMode.isGod( userId ) ) {
                            currentUser = godMode.user( userId ).orElse( null );
                            currentUserView = currentUser != null ? godMode.view() : null;
                        } else {
                            Metadata<UserData> currentUserMetadata =
                                userId != null ? userStorage.getMetadata( userId ).orElse( null ) : null;
                            currentUser = currentUserMetadata != null ? currentUserMetadata.object : null;
                            currentUserView =
                                currentUserMetadata != null ? Users.userMetadataToView( currentUserMetadata ) : null;
                        }

                        if( currentUser == null || currentUser.getCounter() != jwtRefreshToken.getCounter() ) {
                            return Result.failure( AccountValidationMessage.OUTDATED_REFRESH_TOKEN.message() );
                        }

                        Authentication.Token responseAccessToken = jwtTokenGenerator.generateAccessToken( currentUser );
                        Authentication.Token responseRefreshAccessToken = jwtTokenGenerator.generateRefreshToken( currentUser );
                        Authentication authentication = new Authentication( responseAccessToken, responseRefreshAccessToken, currentUserView );

                        responseAccessCookie = Optional.of( SSO.createAccessAndRefreshTokensFromRefreshToken( authentication, sessionManager.cookieDomain, sessionManager.cookieSecure ) );
                        token = responseAccessToken.jwt;
                        tokenStatus = JWTExtractor.TokenStatus.VALID;
                    }

                }
            }
            if( tokenStatus != JWTExtractor.TokenStatus.VALID ) {
                return Result.failure( AccountValidationMessage.INVALID_TOKEN.message() );
            }
            jwtToken = jwtExtractor.decodeJWT( token );
            idOrEmail = jwtToken.getUserId();
            organization = jwtToken.getOrganizationId();
        } else {
            log.trace( "accessToken = null && refreshToken = null" );
        }

        if( hasRealmMismatchError( organization, useOrganizationLogin, realm ) ) {
            return Result.failure( AccountValidationMessage.REALM_MISMATCH.message() );
        }

        if( sessionUserIdOrEmail.isPresent() && idOrEmail == null ) {
            idOrEmail = sessionUserIdOrEmail.get();
        }

        if( idOrEmail == null ) {
            return Result.failure( AccountValidationMessage.JWT_TOKEN_EMPTY.message() );
        }

        UserData userData = findUser( idOrEmail ).orElse( null );

        if( userData == null ) {
            return Result.failure( AccountValidationMessage.LOGIN_USER_NOT_FOUND.message() );
        } else if( userData.banned ) {
            return Result.failure( AccountValidationMessage.USER_BANNED.message() );
        } else if( !userData.user.isConfirmed() ) {
            return Result.failure( AccountValidationMessage.USER_NOT_CONFIRMED.message() );
        }

        if( jwtToken != null && userData.getCounter() != jwtToken.getCounter() ) {
            return Result.failure( AccountValidationMessage.OUTDATED_TOKEN.message() );
        }

        if( !WsSecurity.USER.equals( realm ) ) {
            String role = userData.getRole( realm ).orElse( null );
            if( role == null ) {
                return Result.failure( AccountValidationMessage.REALM_ACCESS_DENIED.message() );
            }

            SecurityRoles allRoles = roles.merge( clientRoles );
            if( !allRoles.granted( role, wssPermissions ) ) {
                return Result.failure( AccountValidationMessage.PERMISSIONS_REQUIRED.message() );
            }
        }

        if( godMode.isGod( userData.getId() ) ) {
            godMode.touch();
        } else {
            userStorage.update( userData.getId(), ud -> {
                ud.lastAccess = DateTime.now( UTC );

                return ud;
            }, userData.getEmail() );
        }

        return Result.success( new UserWithCookies( userData, responseAccessCookie.map( c -> c.accessToken ), responseAccessCookie.map( c -> c.refreshToken ) ) );
    }


    private boolean hasRealmMismatchError( String organization, boolean useOrganizationLogin, String realmString ) {
        log.trace( "hasRealmMismatchError organization {} useOrganizationLogin {} realmString {}", organization, useOrganizationLogin, realmString );

        boolean organizationNotEmpty = !StringUtils.isEmpty( organization );
        boolean realmNotEqualOrganization = !realmString.equals( organization );
        boolean realmNotEqualSystem = !WsSecurity.SYSTEM_REALMS.contains( realmString );
        boolean organizationNotEqualSystem = organization != null && !WsSecurity.SYSTEM_REALMS.contains( organization );

        return organizationNotEmpty && useOrganizationLogin
            && realmNotEqualOrganization
            && realmNotEqualSystem
            && organizationNotEqualSystem;
    }

    @Override
    public Result<? extends User, AuthenticationFailure> getAuthenticated( String idOrEmail, String password, Optional<String> tfaCode ) {
        if( godMode.isGod( idOrEmail ) ) {
            log.warn( "god mode user cannot log in with a password" );
            return Result.failure( UNAUTHENTICATED );
        }

        Optional<UserData> authenticated = userStorage.get( idOrEmail )
            .filter( u -> u.authenticate( password ) );

        return getAuthenticationResult( idOrEmail, tfaCode, authenticated );
    }

    @Override
    public Result<? extends User, AuthenticationFailure>
    getAuthenticated( String idOrEmail, Optional<String> tfaCode ) {
        if( godMode.isGod( idOrEmail ) ) {
            log.warn( "god mode user cannot log in with an external token" );
            return Result.failure( UNAUTHENTICATED );
        }

        Optional<UserData> authenticated = userStorage.get( idOrEmail );
        return getAuthenticationResult( idOrEmail, tfaCode, authenticated );
    }

    private Result<? extends User, AuthenticationFailure> getAuthenticationResult( String idOrEmail, Optional<String> tfaCode, Optional<UserData> authenticated ) {
        if( authenticated.isPresent() ) {
            UserData userData = authenticated.get();
            if( !userData.user.tfaEnabled ) {
                userStorage.update( idOrEmail, user -> {
                    user.lastLogin = DateTime.now( UTC );
                    return user;
                }, userData.getEmail() );
                return Result.success( userData );
            } else {
                if( tfaCode.isEmpty() ) {
                    return Result.failure( TFA_REQUIRED );
                }
                boolean tfaCheck = tfaCode.map( code -> getTOTPCode( userData.user.getSecretKey() ).equals( code ) )
                    .orElse( false );
                return tfaCheck ? Result.success( userData ) : Result.failure( WRONG_TFA_CODE );
            }
        }
        return Result.failure( UNAUTHENTICATED );
    }

    @Override
    public Optional<? extends User> getAuthenticatedByApiKey( String accessKey, String apiKey ) {
        return userStorage.select().filter( u -> u.authenticate( accessKey, apiKey ) ).findAny();
    }
}
