FROM quay.io/keycloak/keycloak:26.8.2 AS builder

ENV KC_DB=postgres \
    KC_HEALTH_ENABLED=true \
    KC_HTTP_ENABLED=true

RUN /opt/keycloak/bin/kc.sh build --db=postgres --health-enabled=true

FROM quay.io/keycloak/keycloak:26.8.2

COPY --from=builder /opt/keycloak/ /opt/keycloak/
COPY --chown=1000:0 start-render.sh /opt/keycloak/bin/start-render.sh
RUN chmod 755 /opt/keycloak/bin/start-render.sh

ENV KC_DB=postgres \
    KC_HTTP_ENABLED=true \
    KC_PROXY_HEADERS=xforwarded \
    KC_HEALTH_ENABLED=true \
    KC_DB_SCHEMA=keycloak

ENTRYPOINT ["/opt/keycloak/bin/start-render.sh"]
