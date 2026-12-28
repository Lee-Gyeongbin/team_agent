package kr.teamagent.chatpolicy.service.impl;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.egovframe.rte.fdl.cmmn.EgovAbstractServiceImpl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import kr.teamagent.chatpolicy.service.ChatPolicyVO;
import kr.teamagent.common.util.KeyGenerate;

@Service
public class ChatPolicyServiceImpl extends EgovAbstractServiceImpl {

    private static final String PRIVACY_BLOCK_MSG = "개인정보(주민등록번호, 전화번호, 이메일)가 포함되어 있어 전송할 수 없습니다. 해당 정보를 삭제한 뒤 다시 질문해 주세요.";

    private static final String BAN_WORD_BLOCK_MSG = "사용할 수 없는 단어가 포함되어 있어 전송할 수 없습니다. 해당 단어를 삭제한 뒤 다시 질문해 주세요.";

    private static final String DAY_LIMIT_MSG = "오늘 사용 가능한 질문 수를 모두 사용했습니다. 내일 다시 이용해 주세요.";

    private static final String MON_LIMIT_MSG = "이번 달 조직의 토큰 사용 한도를 초과했습니다. 관리자에게 문의해 주세요.";

    private static final String MODEL_DAY_REQ_MSG = "이 모델의 오늘 사용 가능 요청 수를 모두 사용했습니다. 내일 다시 이용하거나 다른 모델을 선택해 주세요.";

    private static final String MODEL_DAY_COST_MSG = "이 모델의 오늘 사용 가능 비용을 모두 사용했습니다. 내일 다시 이용하거나 다른 모델을 선택해 주세요.";

    private static final String MODEL_RPM_MSG = "이 모델에 요청이 몰려 있습니다. 잠시 후 다시 시도해 주세요.";

    private static final String MODEL_TPM_MSG = "이 모델의 분당 토큰 사용량이 한도에 도달했습니다. 잠시 후 다시 시도해 주세요.";

    /** 콘텐츠 필터 정책 코드 (TB_CODE CF000001): 개인정보 감지, 욕설/비속어 차단 */
    private static final String PRIVACY_FILTER_CD = "F1";
    private static final String BAN_WORD_FILTER_CD = "F3";

    /** 주민등록번호(생년월일 형식 + 성별 1~8, 체크섬은 2020.10 이후 발급분 때문에 확인하지 않음), 전화번호, 이메일 */
    private static final Pattern[] PRIVACY_PATTERNS = {
        Pattern.compile("(?<!\\d)\\d{2}(0[1-9]|1[0-2])(0[1-9]|[12]\\d|3[01])[-\\s]?[1-8]\\d{6}(?!\\d)"),
        Pattern.compile("(?<!\\d)0(1[016789]|2|[3-6][1-5]|70)[-.\\s]?\\d{3,4}[-.\\s]?\\d{4}(?!\\d)"),
        Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    };

    @Autowired
    ChatPolicyDAO chatPolicyDAO;

    @Autowired
    KeyGenerate keyGenerate;

    /**
     * 금지어/필터링 데이터 조회
     * @return { inputBanWords, outputBanWords }
     * @throws Exception
     */
    public Map<String, Object> selectFilterData() throws Exception {
        Map<String, Object> result = new HashMap<>();
        result.put("inputBanWords", chatPolicyDAO.selectBanWordList("I"));
        result.put("outputBanWords", chatPolicyDAO.selectBanWordList("O"));
        result.put("policies", chatPolicyDAO.selectPolicyList());
        return result;
    }

    /**
     * 금지어/필터링 저장
     * - TB_BAN_WORD: 전체 삭제 후 inputBanWords + outputBanWords INSERT (키 자동 생성)
     * - TB_CONTENT_FLTR: APPLY_YN만 UPDATE
     * @param searchVO inputBanWords, outputBanWords, policies
     * @throws Exception
     */
    @Transactional(rollbackFor = Exception.class)
    public void saveFilterData(ChatPolicyVO.FilterSaveVO searchVO) throws Exception {
        chatPolicyDAO.deleteAllBanWord();

        if (searchVO.getInputBanWords() != null) {
            for (ChatPolicyVO.BanWordVO vo : searchVO.getInputBanWords()) {
                vo.setWordId(keyGenerate.generateTableKey("BW", "TB_BAN_WORD", "WORD_ID"));
                vo.setWordType("I");
                chatPolicyDAO.insertBanWord(vo);
            }
        }
        if (searchVO.getOutputBanWords() != null) {
            for (ChatPolicyVO.BanWordVO vo : searchVO.getOutputBanWords()) {
                vo.setWordId(keyGenerate.generateTableKey("BW", "TB_BAN_WORD", "WORD_ID"));
                vo.setWordType("O");
                chatPolicyDAO.insertBanWord(vo);
            }
        }

        if (searchVO.getPolicies() != null) {
            for (ChatPolicyVO.PolicyVO vo : searchVO.getPolicies()) {
                chatPolicyDAO.updatePolicyApplyYn(vo);
            }
        }
    }

    /**
     * 사용 한도(사용자 일일 요청 수, 조직 월간 토큰)를 넘었으면 안내 문구, 아니면 null. 0/미설정은 무제한
     * @param userId 사용자 ID
     * @throws Exception
     */
    private String selectLimitBlockMsg(String userId) throws Exception {
        ChatPolicyVO.TokenLmtVO lmt = chatPolicyDAO.selectTokenLmt();
        if (lmt == null) {
            return null;
        }
        if (lmt.getDayUserLmt() != null && lmt.getDayUserLmt() > 0
                && chatPolicyDAO.selectDayUserReqCnt(userId) >= lmt.getDayUserLmt()) {
            return DAY_LIMIT_MSG;
        }
        if (lmt.getMonOrgLmt() != null && lmt.getMonOrgLmt() > 0
                && chatPolicyDAO.selectMonOrgTokenSum() >= lmt.getMonOrgLmt()) {
            return MON_LIMIT_MSG;
        }
        return null;
    }

    /**
     * 모델 한도(일일 요청·비용, 분당 요청·토큰)를 넘었으면 안내 문구, 아니면 null. 0/미설정/한도 행 없음은 무제한
     * @param modelId 모델 ID
     * @throws Exception
     */
    private String selectModelLimitBlockMsg(String modelId) throws Exception {
        ChatPolicyVO.ModelLmtVO m = chatPolicyDAO.selectModelLmt(modelId);
        if (m == null) {
            return null;
        }
        if (m.getDayReqLmt() != null && m.getDayReqLmt() > 0 && m.getDayReqCnt() >= m.getDayReqLmt()) {
            return MODEL_DAY_REQ_MSG;
        }
        if (m.getDayCostLmt() != null && m.getDayCostLmt().signum() > 0 && m.getDayCost().compareTo(m.getDayCostLmt()) >= 0) {
            return MODEL_DAY_COST_MSG;
        }
        if (m.getRpmLimit() != null && m.getRpmLimit() > 0 && m.getMinReqCnt() >= m.getRpmLimit()) {
            return MODEL_RPM_MSG;
        }
        if (m.getTpmLimit() != null && m.getTpmLimit() > 0 && m.getMinTokens() >= m.getTpmLimit()) {
            return MODEL_TPM_MSG;
        }
        return null;
    }

    /**
     * 채팅 전송 차단 사유 조회: 사용자·조직 한도, 모델 한도, 켜진 입력 필터(개인정보 F1, 입력 금지어 F3) 순으로 검사해 안내 문구를 돌려주고 통과하면 null
     * @param userId 사용자 ID
     * @param text 사용자 입력
     * @param modelId 모델 ID (비어 있으면 모델 한도는 검사하지 않음)
     * @throws Exception
     */
    public String selectSendBlockMsg(String userId, String text, String modelId) throws Exception {
        String limitMsg = selectLimitBlockMsg(userId);
        if (limitMsg != null) {
            return limitMsg;
        }
        if (modelId != null && !modelId.isEmpty()) {
            String modelMsg = selectModelLimitBlockMsg(modelId);
            if (modelMsg != null) {
                return modelMsg;
            }
        }
        if (text == null || text.isEmpty()) {
            return null;
        }
        List<ChatPolicyVO.PolicyVO> policies = chatPolicyDAO.selectPolicyList();
        if (isApplied(policies, PRIVACY_FILTER_CD) && Arrays.stream(PRIVACY_PATTERNS).anyMatch(p -> p.matcher(text).find())) {
            return PRIVACY_BLOCK_MSG;
        }
        if (isApplied(policies, BAN_WORD_FILTER_CD)) {
            String lower = text.toLowerCase();
            boolean hit = chatPolicyDAO.selectBanWordList("I").stream()
                    .map(ChatPolicyVO.BanWordVO::getWord)
                    .filter(w -> w != null && !w.trim().isEmpty())
                    .anyMatch(w -> lower.contains(w.trim().toLowerCase()));
            if (hit) {
                return BAN_WORD_BLOCK_MSG;
            }
        }
        return null;
    }

    private static boolean isApplied(List<ChatPolicyVO.PolicyVO> policies, String filterCd) {
        return policies.stream().anyMatch(p -> filterCd.equals(p.getFilterCd()) && "Y".equals(p.getApplyYn()));
    }

    /**
     * 토큰 제한 설정 조회 (최신 1건)
     * @return TokenLmtVO
     * @throws Exception
     */
    public ChatPolicyVO.TokenLmtVO selectTokenLmt() throws Exception {
        return chatPolicyDAO.selectTokenLmt();
    }

    /**
     * 토큰 제한 설정 저장 (ON DUPLICATE KEY UPDATE)
     * @param tokenLmtVO TokenLmtVO
     * @return 저장된 TokenLmtVO
     * @throws Exception
     */
    public ChatPolicyVO.TokenLmtVO saveTokenLmt(ChatPolicyVO.TokenLmtVO tokenLmtVO) throws Exception {
        if (tokenLmtVO.getLimitId() == null || tokenLmtVO.getLimitId().trim().isEmpty()) {
            tokenLmtVO.setLimitId(keyGenerate.generateTableKey("TL", "TB_TOKEN_LMT", "LIMIT_ID"));
        }
        chatPolicyDAO.insertTokenLmt(tokenLmtVO);
        return tokenLmtVO;
    }

}
