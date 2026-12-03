package kr.teamagent.inq.service.impl;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.jsoup.Jsoup;
import org.springframework.stereotype.Service;

import kr.teamagent.common.CommonVO;
import kr.teamagent.common.system.service.impl.CommonServiceImpl;
import kr.teamagent.common.util.CommonUtil;
import kr.teamagent.common.util.SessionUtil;
import kr.teamagent.inq.service.InqVO;

@Service
public class BoardMentionService {
    private static final Pattern MENTION = Pattern.compile(
            "(?<![^\\s])(?:@([^@()\\n]{1,40}?)\\(([A-Za-z0-9_.-]+)\\)|(@all)(?=\\s|$))",
            Pattern.UNICODE_CHARACTER_CLASS);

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
        // 기존 공유 알림과 같이 "{보낸 사람}님이 ~" 형식으로 보낸다
        String senderNm = CommonUtil.nullToBlank(SessionUtil.getUserVO() != null ? SessionUtil.getUserVO().getUserNm() : "");
        String content = senderNm + "님이 " + (inquiry == null ? "아이디어" : "문의하기") + " 댓글에서 회원님을 멘션했습니다.";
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
            notify.setNotifyTyCd(inquiry == null ? "BI" : "BQ");
            notify.setTitle("댓글 멘션");
            notify.setContent(content);
            notify.setRefId(commentId);
            commonService.insertNotify(notify);
        }
    }

    /** 멘션 선택 목록 — 알림 대상과 같되, 자기 자신은 멘션할 이유가 없으므로 뺀다 */
    public java.util.List<java.util.Map<String, String>> selectMentionCandidates(InqVO inquiry) throws Exception {
        String userId = SessionUtil.getUserId();
        return selectRecipients(inquiry).stream()
                .filter(user -> !userId.equals(user.get("createUserId")))
                .collect(Collectors.toList());
    }

    public java.util.List<java.util.Map<String, String>> selectRecipients(InqVO inquiry) throws Exception {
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
