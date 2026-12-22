package kr.teamagent.prompt.service;

import java.util.List;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class PromptVO {

    /** TB_PROMPT */
    private String promptId;
    private String promptTypeCd;
    private String content;
    private String applyLlmYn;
    private String sysPtYn;
    private Integer priority;
    private String useYn;
    private String createDt;
    private String modifyDt;


    /** TB_CODE 조인 (PR000001) */
    private String promptName;

    /** TB_AGENT */
    @Getter
    @Setter
    public static class AgentVO {
        private String agentId;
        private String agentNm;
    }

    /** 프롬프트 적용 에이전트 목록 */
    @Getter
    @Setter
    public static class PromptAppAgtVO extends AgentVO {
        private String promptId;
        private String applyYn;
    }

    /** 시스템 프롬프트 저장 폼 (PromptVO + 적용 에이전트 목록) */
    @Getter
    @Setter
    public static class SaveFormVO extends PromptVO {
        private List<PromptAppAgtVO> promptAppAgtList;
    }

}
