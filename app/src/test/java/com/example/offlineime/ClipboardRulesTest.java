package com.example.offlineime;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class ClipboardRulesTest {
    @Test public void protectsLabeledSecretsWithoutBreakingPlainNumbers() {
        for(String v:new String[]{"验证码是123456","OTP: 674329","密码：abcd1234","https://example.org/?token=test",
                "4111 1111 1111 1111","11010119900101123X","1234 is your verification code"})
            assertTrue(v,ClipboardRules.sensitive(v,false));
        assertFalse(ClipboardRules.sensitive("订单 123456",false));
        assertFalse(ClipboardRules.sensitive("13800000000",false));
        assertTrue(ClipboardRules.sensitive("13800000000",true));
    }
    @Test public void gapsRejectPrivatePausedAndDeletedCopies() {
        assertFalse(ClipboardRules.canCapture(120,false,100,140));
        assertFalse(ClipboardRules.canCapture(140,true,100,140));
        assertFalse(ClipboardRules.canCapture(150,false,150,140));
        assertFalse(ClipboardRules.canCapture(0,false,100,140));
        assertTrue(ClipboardRules.canCapture(0,true,100,140));
        assertTrue(ClipboardRules.canCapture(151,false,150,140));
    }
    @Test public void detectsCategories() {
        assertEquals("链接",ClipboardRules.category("https://example.org/"));
        assertEquals("电话",ClipboardRules.category("13800000000"));
        assertEquals("邮箱",ClipboardRules.category("test@example.org"));
        assertEquals("数字",ClipboardRules.category("12345"));
        assertEquals("地址",ClipboardRules.category("杭州市文一路100号"));
        assertEquals("文本",ClipboardRules.category("开心输入法"));
    }
    @Test public void searchCombinesPrivacyCategoryAndQuery() {
        List<ClipboardHistoryStore.Entry> rows=Arrays.asList(
                new ClipboardHistoryStore.Entry("https://example.org/?token=abc",1,false),
                new ClipboardHistoryStore.Entry("https://example.org/home",2,true),
                new ClipboardHistoryStore.Entry("example.org",3,false));
        assertEquals(Collections.singletonList(rows.get(1)),ClipboardRules.filter(rows,"链接","EXAMPLE",true,false));
    }
    @Test public void oneHourKeepsPinsAndBoundary() {
        List<ClipboardHistoryStore.Entry> rows=Arrays.asList(new ClipboardHistoryStore.Entry("old",1,false),
                new ClipboardHistoryStore.Entry("pin",1,true),new ClipboardHistoryStore.Entry("edge",100,false));
        assertEquals(rows.subList(1,3),ClipboardHistoryStore.applyPolicy(rows,50,-1,3600100));
    }
    @Test public void capacityAndReorder() {
        String value=new String(new char[32768]).replace((char)0,'文');
        assertTrue(ClipboardHistoryStore.canStore(value));
        assertFalse(ClipboardHistoryStore.canStore(value+"字"));
        List<ClipboardHistoryStore.Entry> rows=new ArrayList<>();
        for(int i=0;i<510;i++) rows.add(new ClipboardHistoryStore.Entry("item"+i,i,false));
        assertEquals(500,ClipboardHistoryStore.applyPolicy(rows,500,0,1000).size());
        rows.clear();
        for(int i=0;i<100;i++) rows.add(new ClipboardHistoryStore.Entry(value,i,false));
        assertEquals(53,ClipboardHistoryStore.applyPolicy(rows,500,0,1000).size());
        rows=Arrays.asList(new ClipboardHistoryStore.Entry("A",1,true,100),new ClipboardHistoryStore.Entry("B",2,true,50));
        assertEquals(rows,ClipboardHistoryStore.applyPolicy(rows,50,0,1000));
    }
}
