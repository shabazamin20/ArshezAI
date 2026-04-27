package com.hragent.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * Serves index.html for all React Router client-side routes.
 *
 * When a user refreshes the browser on /dashboard or /requisitions/42/edit,
 * the browser requests that path from the server. Without this controller,
 * Spring Boot would return a 404. This forwards such requests to index.html
 * so React Router can handle the route on the client side.
 *
 * Spring MVC routes are matched most-specific first, so /api/** controllers
 * take priority and this only fires for unmatched HTML requests.
 */
@Controller
public class SpaFallbackController {

    @RequestMapping(value = {
            "/login", "/register",
            "/dashboard",
            "/requisitions", "/requisitions/**",
            "/interview/**"
    })
    public String spa() {
        return "forward:/index.html";
    }
}
