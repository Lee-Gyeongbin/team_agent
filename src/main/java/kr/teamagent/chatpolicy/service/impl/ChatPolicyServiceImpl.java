package kr.teamagent.chatpolicy.service.impl;

import java.util.HashMap;
import java.util.Map;

import org.egovframe.rte.fdl.cmmn.EgovAbstractServiceImpl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import kr.teamagent.chatpolicy.service.ChatPolicyVO;
import kr.teamagent.common.util.KeyGenerate;

@Service
public class ChatPolicyServiceImpl extends EgovAbstractServiceImpl {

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
