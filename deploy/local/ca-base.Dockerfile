# LOCAL ONLY. Wraps a base image so builds trust a TLS-intercepting proxy's CA.
# Used by deploy/local/build-behind-proxy.sh; never by CI or production.
ARG BASE
FROM ${BASE}
COPY ca-bundle.crt /etc/ssl/certs/ca-certificates.crt
ENV SSL_CERT_FILE=/etc/ssl/certs/ca-certificates.crt \
    NODE_EXTRA_CA_CERTS=/etc/ssl/certs/ca-certificates.crt \
    CARGO_HTTP_CAINFO=/etc/ssl/certs/ca-certificates.crt \
    GIT_SSL_CAINFO=/etc/ssl/certs/ca-certificates.crt
