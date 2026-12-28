package kr.teamagent.chatpolicy.service.impl;

import java.util.List;

import org.springframework.stereotype.Repository;

import egovframework.com.cmm.service.impl.EgovComAbstractDAO;
import kr.teamagent.chatpolicy.service.ChatPolicyVO;

@Repository
public class ChatPolicyDAO extends EgovComAbstractDAO {

    /**
     * 콘텐츠 필터 정책 목록 조회
     * @return
     * @throws Exception
     */
    public List<ChatPolicyVO.PolicyVO> selectPolicyList() throws Exception {
        return selectList("chatpolicy.selectPolicyList");
    }

    /**
     * 금지어 목록 조회
     * @param wordType I(입력) / O(출력)
     * @return
     * @throws Exception
     */
    public List<ChatPolicyVO.BanWordVO> selectBanWordList(String wordType) throws Exception {
        return selectList("chatpolicy.selectBanWordList", wordType);
    }

    /**
     * 금지어 전체 삭제
     * @throws Exception
     */
    public void deleteAllBanWord() throws Exception {
        delete("chatpolicy.deleteAllBanWord");
    }

    /**
     * 금지어 등록
     * @param vo BanWordVO
     * @throws Exception
     */
    public void insertBanWord(ChatPolicyVO.BanWordVO vo) throws Exception {
        insert("chatpolicy.insertBanWord", vo);
    }

    /**
     * 콘텐츠 필터 정책 APPLY_YN 수정
     * @param vo PolicyVO (filterCd, applyYn)
     * @throws Exception
     */
    public void updatePolicyApplyYn(ChatPolicyVO.PolicyVO vo) throws Exception {
        update("chatpolicy.updatePolicyApplyYn", vo);
    }

    /**
     * 토큰 제한 설정 조회 (최신 1건)
     * @return TokenLmtVO
     * @throws Exception
     */
    public ChatPolicyVO.TokenLmtVO selectTokenLmt() throws Exception {
        return selectOne("chatpolicy.selectTokenLmt");
    }

    /**
     * 사용자 일일 채팅 요청 수 조회
     * @param userId 사용자 ID
     * @return 오늘 요청 수
     * @throws Exception
     */
    public int selectDayUserReqCnt(String userId) throws Exception {
        return selectOne("chatpolicy.selectDayUserReqCnt", userId);
    }

    /**
     * 조직 월간 채팅 토큰 합계 조회
     * @return 이번 달 토큰 합계
     * @throws Exception
     */
    public long selectMonOrgTokenSum() throws Exception {
        return selectOne("chatpolicy.selectMonOrgTokenSum");
    }

    /**
     * 모델 한도와 오늘·최근 60초 사용량 조회 (한도 행이 없으면 null)
     * @param modelId 모델 ID
     * @return ModelLmtVO
     * @throws Exception
     */
    public ChatPolicyVO.ModelLmtVO selectModelLmt(String modelId) throws Exception {
        return selectOne("chatpolicy.selectModelLmt", modelId);
    }

    /**
     * 토큰 제한 설정 저장 (ON DUPLICATE KEY UPDATE)
     * @param vo TokenLmtVO
     * @throws Exception
     */
    public void insertTokenLmt(ChatPolicyVO.TokenLmtVO vo) throws Exception {
        insert("chatpolicy.insertTokenLmt", vo);
    }

}
