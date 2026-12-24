package kr.teamagent.inq.web;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import kr.teamagent.common.permission.RequirePermission;
import kr.teamagent.common.system.service.impl.BoardMentionService;
import kr.teamagent.inq.service.impl.InqServiceImpl;

@RestController
public class BoardMentionController {
    private final BoardMentionService boardMentionService;
    private final InqServiceImpl inqService;

    public BoardMentionController(BoardMentionService boardMentionService, InqServiceImpl inqService) {
        this.boardMentionService = boardMentionService;
        this.inqService = inqService;
    }

    @GetMapping("/idea/mention/users.do")
    @RequirePermission(menu = "/idea", type = RequirePermission.Type.READ)
    public Map<String, List<Map<String, String>>> ideaUsers() throws Exception {
        return Map.of("list", boardMentionService.selectMentionCandidates(null));
    }

    @GetMapping("/inq/mention/users.do")
    @RequirePermission(menu = "/inq", type = RequirePermission.Type.READ)
    public Map<String, List<Map<String, String>>> inquiryUsers(@RequestParam("inqId") String inqId) throws Exception {
        return Map.of("list", inqService.selectMentionUsers(inqId, false));
    }

    @GetMapping("/inq/manage/mention/users.do")
    @RequirePermission(menu = "/inq-manage", type = RequirePermission.Type.READ)
    public Map<String, List<Map<String, String>>> managedInquiryUsers(@RequestParam("inqId") String inqId) throws Exception {
        return Map.of("list", inqService.selectMentionUsers(inqId, true));
    }
}
