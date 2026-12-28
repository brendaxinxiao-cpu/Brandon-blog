package com.aurora.controller;

import com.aurora.model.vo.ResultVO;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
public class DeploymentController {
    private final BuildProperties build;

    public DeploymentController(ObjectProvider<BuildProperties> builds) {
        this.build = builds.getIfAvailable();
    }

    @GetMapping("/deploy/version")
    public ResponseEntity<ResultVO<Map<String, String>>> version() {
        Map<String, String> data = new LinkedHashMap<>();
        data.put("releaseId", build == null ? "local" : build.get("releaseId"));
        if (build != null && build.getTime() != null) {
            data.put("builtAt", build.getTime().toString());
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ResultVO.ok(data));
    }
}
