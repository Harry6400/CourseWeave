package com.smartcourse.backend.service;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static com.smartcourse.backend.service.ClassroomChecks.*;

class StepEvidenceTest {
    Mark evaluateSteps(String type,List<Integer> input,List<Integer> steps){
        var d=new Draft(1L,"lesson",1,null,type,input,input);
        var q=exercise(type,input);
        var p=new Preview("",d,"",1L,"","",q,q,true);
        return evaluate(new Answer(1L,"FIRST",steps.get(steps.size()-1),"SURE",false,null,steps),p);
    }

    @Test void luckyFinalAnswerDoesNotEraseEarlierMismatch(){
        var values=List.of(3,2,1);
        var mark=evaluateSteps("SUM",values,List.of(3,2,6));
        assertThat(mark.correct()).isFalse();
        assertThat(mark.evidence()).contains("第 2 步","待追问");
        assertThat(evaluateSteps("SUM",values,values).evidence()).contains("覆盖");
        assertThat(evaluateSteps("SUM",List.of(-99,-99),List.of(-99,-198)).correct()).isTrue();
        assertThatThrownBy(()->evaluateSteps("SUM",values,List.of(6))).hasMessageContaining("每一步");
    }

    @Test void duplicatesAreDetectedEvenWhenNotAdjacent(){
        var values=List.of(1,2,1,4);
        assertThat(evaluateSteps("UNIQUE",values,List.of(1,2,3,4)).evidence()).contains("第 3 步","重复值");
        assertThat(evaluateSteps("UNIQUE",values,List.of(1,2,2,3)).correct()).isTrue();
    }

    @Test void sameWrongCountCanMeanIncludingZeroOrNegatives(){
        var input=List.of(2,0,-1,3);
        assertThat(evaluateSteps("POSITIVE",input,List.of(1,2,2,3)).evidence()).contains("零也计");
        assertThat(evaluateSteps("POSITIVE",input,List.of(1,1,2,3)).evidence()).contains("非零");
        assertThat(evaluateSteps("POSITIVE",input,List.of(1,1,1,2)).correct()).isTrue();
    }
}
