plugins {
    id("oap.java-convention")
}

val oap = libs.versions.oap.get()

dependencies {
    api(project(":oap-account-api"))
    api(project(":oap-account-social"))

    api("oap:oap-stdlib:$oap")
    api("oap:oap-http:$oap")
    api("oap:oap-application:$oap")
    api("oap:oap-http-prometheus:$oap")
    api("oap:oap-ws-sso:$oap")
    api("oap:oap-ws:$oap")
    api("oap:oap-ws-api-ws:$oap")
    api("oap:oap-ws-openapi-ws:$oap")
    api("oap:oap-ws-sso-api:$oap")
    api("oap:oap-ws-admin-ws:$oap")
    api("oap:oap-mail:$oap")
    api("oap:oap-mail-mongo:$oap")
    api("oap:oap-logstream:$oap")
    api("oap:oap-storage:$oap")
    api("oap:oap-storage-mongo:$oap")

    implementation(libs.bcprov)

    testImplementation("oap:oap-ws-test:$oap")
    testImplementation("oap:oap-stdlib-test:$oap")
}
