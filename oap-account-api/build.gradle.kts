plugins {
    id("oap.java-convention")
}

val oap = libs.versions.oap.get()

dependencies {
    api("oap:oap-stdlib:$oap")
    api("oap:oap-ws-sso-api:$oap")
    api("oap:oap-ws-openapi-annotations:$oap")
    api("oap:oap-ws-sso:$oap")

    testImplementation("oap:oap-ws-test:$oap")
}
