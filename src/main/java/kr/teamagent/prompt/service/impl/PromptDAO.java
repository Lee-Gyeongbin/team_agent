package kr.teamagent.prompt.service.impl;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Repository;

import egovframework.com.cmm.service.impl.EgovComAbstractDAO;
import kr.teamagent.prompt.service.PromptVO;

@Repository
public class PromptDAO extends EgovComAbstractDAO {

    /**
     * 시스템 프롬프트 목록 조회
     * @return
     * @throws Exception
     */
    public List<PromptVO> selectSystemPromptList() throws Exception {
        return selectList("prompt.selectSystemPromptList");
    }

    /**
     * 시스템 프롬프트 본문 조회
     * @param param promptId, sysPtYn
     * @return CONTENT
     * @throws Exception
     */
    public String selectPromptContent(Map<String, Object> param) throws Exception {
        return selectOne("prompt.selectPromptContent", param);
    }

    /**
     * 시스템 프롬프트 등록/수정
     * @param vo
     * @throws Exception
     */
    public void insertSystemPrompt(PromptVO vo) throws Exception {
        insert("prompt.insertSystemPrompt", vo);
    }

    /**
     * 프롬프트 적용 에이전트 저장 (ON DUPLICATE KEY UPDATE)
     * @param vo PromptAppAgtVO (promptId, agentId, applyYn)
     * @throws Exception
     */
    public void insertPromptAppAgt(PromptVO.PromptAppAgtVO vo) throws Exception {
        insert("prompt.insertPromptAppAgt", vo);
    }

    /**
     * 시스템 프롬프트 적용 에이전트 삭제 (PROMPT_ID 기준)
     * @param vo promptId 필수
     * @return 삭제 행 수
     * @throws Exception
     */
    public int deletePromptAppAgtByPromptId(PromptVO vo) throws Exception {
        return delete("prompt.deletePromptAppAgtByPromptId", vo);
    }

    /**
     * 시스템 프롬프트 삭제
     * @param vo promptId 필수
     * @return 삭제 행 수
     * @throws Exception
     */
    public int deleteSystemPrompt(PromptVO vo) throws Exception {
        return delete("prompt.deleteSystemPrompt", vo);
    }

    /**
     * 에이전트 매핑 프롬프트 본문 조회 (TB_PROMPT_APPLY_AGT JOIN)
     * @param agentId 에이전트 ID
     * @return CONTENT
     * @throws Exception
     */
    public String selectPromptContentByAgentId(String agentId) throws Exception {
        return selectOne("prompt.selectPromptContentByAgentId", agentId);
    }

    /**
     * 에이전트 + STAGE_CD 기준 프롬프트 목록 조회 (PRIORITY 순)
     * STAGE_CD = 'ALL' 또는 지정 stageCd 에 해당하는 프롬프트를 우선순위 순으로 반환
     * @param agentId  에이전트 ID
     * @param stageCd  단계 코드 (예: 'S1_EXTRACT')
     * @return CONTENT 목록
     * @throws Exception
     */
    public List<String> selectPromptContentListByAgentIdAndStageCd(String agentId, String stageCd) throws Exception {
        java.util.Map<String, Object> param = new java.util.HashMap<>();
        param.put("agentId", agentId);
        param.put("stageCd", stageCd);
        return selectList("prompt.selectPromptContentListByAgentIdAndStageCd", param);
    }

    /**
     * 에이전트 목록 조회
     * @return
     * @throws Exception
     */
    public List<PromptVO.AgentVO> selectAgentList() throws Exception {
        return selectList("prompt.selectAgentList");
    }

    /**
     * 프롬프트 적용 에이전트 목록 조회
     * @return
     * @throws Exception
     */
    public List<PromptVO.PromptAppAgtVO> selectPromptAppAgtList() throws Exception {
        return selectList("prompt.selectPromptAppAgtList");
    }

}
