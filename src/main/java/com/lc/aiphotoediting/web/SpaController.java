package com.lc.aiphotoediting.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 前端构建产物由 Spring Boot 同源托管；浏览器直接刷新这些前端路由时回退到 index.html，
 * 由 React Router 接续渲染。新增前端路由时同步补到这里与 {@code SecurityConfig} 的放行列表。
 */
@Controller
public class SpaController {

    @GetMapping({
            "/auth",
            "/create",
            "/editor",
            "/editor/{id}",
            "/marketing",
            "/marketing/{id}",
            "/batch",
            "/batch/{id}",
            "/candidates/{id}"
    })
    public String index() {
        return "forward:/index.html";
    }
}
