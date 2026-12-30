/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.battles.maps.parser;

import gtanks.battles.maps.parser.map.Map;
import java.io.File;
import javax.xml.bind.JAXBContext;
import javax.xml.bind.JAXBException;
import javax.xml.bind.Unmarshaller;

public class Parser {
    private final JAXBContext context;

    public Parser() throws JAXBException {
        this.context = JAXBContext.newInstance(Map.class);
    }

    public Map parseMap(File file) throws JAXBException {
        Unmarshaller unmarshaller = this.context.createUnmarshaller();
        return (Map)unmarshaller.unmarshal(file);
    }
}
