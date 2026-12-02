package com.sanosysalvos.bff.security;

import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;

/* Version de la experiencia a la que accede el usuario, segun sus grupos de Cognito (v1, v2, v3). Gana la más alta; sin grupo cuenta como 1. */
public final class VersionUsuario {

    public static final int MINIMA = 1;

    private VersionUsuario() {
    }

    public static int desde(Jwt token) {
        return token == null ? MINIMA : desde(token.getClaimAsStringList("cognito:groups"));
    }

    public static int desde(List<String> grupos) {
        int version = MINIMA;
        if (grupos == null) {
            return version;
        }
        for (String grupo : grupos) {
            if (grupo != null && grupo.matches("v[1-9]")) {
                version = Math.max(version, Integer.parseInt(grupo.substring(1)));
            }
        }
        return version;
    }
}
