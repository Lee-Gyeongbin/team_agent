package kr.teamagent.common.system.service.impl;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.jsoup.Jsoup;
import org.springframework.stereotype.Service;

import kr.teamagent.common.CommonVO;
import kr.teamagent.common.util.SessionUtil;
import kr.teamagent.inq.service.InqVO;
import kr.teamagent.inq.service.impl.InqDAO;

/** 아이디어·문의하기 댓글 멘션 — 멘션 대상 조회와 멘션·답글 알림 발송 */
@Service
public class BoardMentionService {
    private static final Pattern MENTION = Pattern.compile(
            "(?<![^\\s])(?:@([^@()\\n]{1,40}?)\\(([A-Za-z0-9_.-]+)\\)|(@all)(?=\\s|$))",
            Pattern.UNICODE_CHARACTER_CLASS);
    /** 알림 유형 공통코드(NF000001) */
    private static final String NOTIFY_TY_IDEA = "ID";
    private static final String NOTIFY_TY_INQ_USER = "II";
    private static final String NOTIFY_TY_INQ_MANAGE = "IM";

    private final InqDAO inqDAO;
    private final CommonServiceImpl commonService;

    public BoardMentionService(InqDAO inqDAO, CommonServiceImpl commonService) {
        this.inqDAO = inqDAO;
        this.commonService = commonService;
    }

    public void notifyNewMentions(String text, String previousText, String commentId, InqVO inquiry) throws Exception {
        Set<String> mentions = findMentions(text);
        if (mentions.isEmpty()) {
            return;
        }
        Set<String> previousMentions = findMentions(previousText);
        if (previousMentions.containsAll(mentions) || previousMentions.contains("@all")) {
            return;
        }

        String senderId = SessionUtil.getUserId();
        // 보낸 사람은 알림 상단(SEND_USER_ID)에 표시되므로 내용에는 넣지 않는다
        String content = "회원님을 " + (inquiry == null ? "아이디어" : "문의하기") + " 댓글에서 멘션했습니다.";
        for (var user : selectRecipients(inquiry)) {
            String userId = user.get("createUserId");
            String mention = "@" + user.get("userNm") + "(" + userId + ")";
            if (senderId.equals(userId) || previousMentions.contains(mention)
                    || (!mentions.contains("@all") && !mentions.contains(mention))) {
                continue;
            }
            CommonVO.NotifyVO notify = new CommonVO.NotifyVO();
            notify.setUserId(userId);
            notify.setSendUserId(senderId);
            notify.setNotifyTyCd(notifyTyCd(inquiry, user));
            notify.setTitle("댓글 멘션");
            notify.setContent(content);
            notify.setRefId(commentId);
            commonService.insertNotify(notify);
        }
    }

    /**
     * 아이디어 답글 알림 — 상위 댓글 작성자에게 보낸다.
     * 본인 댓글에 단 답글이거나, 같은 답글에서 이미 멘션(@all 포함)으로 알림을 받는 경우에는 보내지 않는다.
     */
    public void notifyIdeaReply(String text, String parentAuthorId, String commentId) throws Exception {
        String senderId = SessionUtil.getUserId();
        if (parentAuthorId == null || parentAuthorId.isEmpty() || parentAuthorId.equals(senderId)) {
            return;
        }
        Set<String> mentions = findMentions(text);
        boolean mentioned = mentions.contains("@all")
                || mentions.stream().anyMatch(mention -> mention.endsWith("(" + parentAuthorId + ")"));
        if (mentioned) {
            return;
        }
        CommonVO.NotifyVO notify = new CommonVO.NotifyVO();
        notify.setUserId(parentAuthorId);
        notify.setSendUserId(senderId);
        notify.setNotifyTyCd(NOTIFY_TY_IDEA);
        notify.setTitle("댓글 답글");
        notify.setContent("회원님의 아이디어 댓글에 답글을 남겼습니다.");
        notify.setRefId(commentId);
        commonService.insertNotify(notify);
    }

    /**
     * 멘션 알림 유형 — 공통코드 NF000001의 ID(아이디어) / IM(문의하기 관리) / II(문의하기)만 쓴다.
     * 문의 멘션은 받는 사람이 문의하기 관리 화면을 볼 수 있으면 IM, 아니면 II로 보내 상세보기가 열리는 화면으로 이동시킨다.
     */
    private static String notifyTyCd(InqVO inquiry, Map<String, String> recipient) {
        if (inquiry == null) {
            return NOTIFY_TY_IDEA;
        }
        return "Y".equals(recipient.get("manageYn")) ? NOTIFY_TY_INQ_MANAGE : NOTIFY_TY_INQ_USER;
    }

    /** 멘션 선택 목록 — 알림 대상과 같되, 자기 자신은 멘션할 이유가 없으므로 뺀다 (권한 정보는 내려주지 않는다) */
    public List<Map<String, String>> selectMentionCandidates(InqVO inquiry) throws Exception {
        String userId = SessionUtil.getUserId();
        return selectRecipients(inquiry).stream()
                .filter(user -> !userId.equals(user.get("createUserId")))
                .map(user -> Map.of("createUserId", user.get("createUserId"), "userNm", String.valueOf(user.getOrDefault("userNm", ""))))
                .collect(Collectors.toList());
    }

    private List<Map<String, String>> selectRecipients(InqVO inquiry) throws Exception {
        if (inquiry == null) {
            return inqDAO.selectBoardMentionRecipients("/idea", null, false);
        }
        return inqDAO.selectBoardMentionRecipients("/inq-manage", inquiry.getCrtrId(), !"Y".equals(inquiry.getSecretYn()));
    }

    public static String htmlText(String html) {
        return Jsoup.parseBodyFragment(html).body().wholeText();
    }

    private static Set<String> findMentions(String text) {
        Set<String> mentions = new HashSet<>();
        Matcher matcher = MENTION.matcher(text);
        while (matcher.find()) {
            mentions.add(matcher.group());
        }
        return mentions;
    }
}
