package com.technova.tagstudio.controller;

import com.technova.tagstudio.dto.YoutubeActivityDTO;
import com.technova.tagstudio.service.YoutubeActivityService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/youtube")
public class YoutubeApiController {

    private static final Logger logger = LoggerFactory.getLogger(YoutubeApiController.class);

    private final YoutubeActivityService youtubeActivityService;

    public YoutubeApiController(YoutubeActivityService youtubeActivityService) {
        this.youtubeActivityService = youtubeActivityService;
    }

    @GetMapping("/activity")
    public ResponseEntity<YoutubeActivityDTO> getYoutubeActivity(@RequestParam("q") String query) {
        if (query == null || query.trim().isEmpty()) {
            return ResponseEntity.badRequest().body(youtubeActivityService.getActivityForQuery(""));
        }
        logger.info("REST request for YouTube activity query received");
        YoutubeActivityDTO activity = youtubeActivityService.getActivityForQuery(query);
        return ResponseEntity.ok(activity);
    }
}
