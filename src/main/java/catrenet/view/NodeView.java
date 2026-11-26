/*
 *  NodeView.java Copyright (C) 2024 Daniel H. Huson
 *
 *  (Some files contain contributions from other authors, who are then mentioned separately.)
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU General Public License for more details.
 *
 *  You should have received a copy of the GNU General Public License
 *  along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package catrenet.view;

import catrenet.model.MoleculeType;
import catrenet.model.Reaction;
import javafx.scene.paint.Color;
import javafx.scene.shape.Shape;
import jloda.fx.control.RichTextLabel;
import jloda.fx.shapes.CircleShape;
import jloda.fx.shapes.SquareShape;
import jloda.fx.util.ProgramProperties;
import jloda.graph.Node;

import java.util.Collection;

/**
 * node view
 * Daniel Huson, 2.2020
 */
public class NodeView {
    public enum NodeStyle {Square, Circle, BoldSquare, BoldCircle}

    private final Node v;
    private final Shape shape;
    private final RichTextLabel text;
    private String labelText = ""; // the text of the label, without the font and size that the label adds to it

    private final NodeStyle reactionNodeStyle = NodeStyle.valueOf(ProgramProperties.get("reactionNodeStyle", NodeStyle.Square.name()));
    private final NodeStyle moleculeNodeStyle = NodeStyle.valueOf(ProgramProperties.get("moleculeNodeStyle", NodeStyle.Circle.name()));
    private final NodeStyle foodNodeStyle = NodeStyle.valueOf(ProgramProperties.get("foodNodeStyle", NodeStyle.BoldCircle.name()));
    private final NodeStyle andNodeStyle = NodeStyle.valueOf(ProgramProperties.get("andNodeStyle", NodeStyle.Circle.name()));

    private final Color reactionNodeFillColor = ProgramProperties.get("reactionNodeFillColor", Color.WHITE);
    private final Color moleculeNodeFillColor = ProgramProperties.get("moleculeNodeFillColor", Color.WHITE);
    private final Color foodNodeFillColor = ProgramProperties.get("foodNodeFillColor", Color.WHITE);
    private final Color andNodeFillColor = ProgramProperties.get("andNodeFillColor", Color.WHITE);

    private final int reactionNodeSize = ProgramProperties.get("reactionNodeSize", 10);
    private final int moleculeNodeSize = ProgramProperties.get("moleculeNodeSize", 10);
    private final int foodNodeSize = ProgramProperties.get("foodNodeSize", 10);
    private final int andNodeSize = ProgramProperties.get("andNodeSize", 10);

    private NodeView() {
        v = null;
        shape = null;
        text = null;
    }

    /**
     * constructor
     *
	 */
    public NodeView(ReactionGraphView graphView, Collection<MoleculeType> food, Node v, double x, double y) {
        this.v = v;
        var doc = graphView.getDocument();

        if (v.getInfo() instanceof Reaction) {
            shape = createShape(getReactionNodeShape(), getReactionNodeSize(), getReactionNodeFillColor());
            text = new RichTextLabel(toRichText(labelText = doc.getDisplayLabel(((Reaction) v.getInfo()).getName())));
            text.setLayoutX(getReactionNodeSize() + 2);
            text.setLayoutY(-ReactionGraphView.getFont().getSize() / 2);
            graphView.setupMouseInteraction(text, text, v, null);
           // text.setBackground(labelBackground);
        } else if (v.getInfo() instanceof MoleculeType) {
            if (food.contains((MoleculeType) v.getInfo()))
                shape = createShape(getFoodNodeShape(), getFoodNodeSize(), getFoodNodeFillColor());
            else
                shape = createShape(getMoleculeNodeShape(), getMoleculeNodeSize(), getMoleculeNodeFillColor());
            text = new RichTextLabel(toRichText(labelText = doc.getDisplayLabel(((MoleculeType) v.getInfo()).getName())));
            text.setLayoutX(getFoodNodeSize() + 2);
            text.setLayoutY(-ReactionGraphView.getFont().getSize() / 2);
            graphView.setupMouseInteraction(text, text, v, null);
            // text.setBackground(labelBackground);
        } else if (v.getInfo() instanceof ReactionGraphView.AndNode) {
            shape = createShape(getAndNodeShape(), getAndNodeSize(), getAndNodeFillColor());
            shape.setStrokeWidth(1);

            labelText = "&";
            text = new RichTextLabel("&");
            text.setFontFamily("Courier New");
            text.setFontSize(8);
            text.setLayoutX(-4);
            text.setLayoutY(-8);
            graphView.setupMouseInteraction(text, shape, v, null);

        } else {
            System.err.println("Unsupported node type: " + v.getInfo());
            shape = new CircleShape(10);
            shape.setFill(Color.RED);
            shape.setStrokeWidth(2);

            text = new RichTextLabel(toRichText(labelText = doc.getDisplayLabel(((Reaction) v.getInfo()).getName())));
            text.setLayoutX(10);
            graphView.setupMouseInteraction(text, text, v, null);
            // text.setBackground(labelBackground);
        }

        shape.setTranslateX(x);
        shape.setTranslateY(y);
        graphView.setupMouseInteraction(shape, shape, v, null);

        // setupMouseInteraction(text, shape, v, null);
        text.setFontFamily(ReactionGraphView.getFont().getFamily());
        text.setFontSize(ReactionGraphView.getFont().getSize());
        text.getStyleClass().add("above-label");
        text.translateXProperty().bind(shape.translateXProperty());
        text.translateYProperty().bind(shape.translateYProperty());
        text.setUserData(labelText);
    }

    /**
     * gets the text of the label as plain text. The text of the label itself also contains its font and size
     */
    public String getLabelText() {
        return labelText;
    }

    /**
     * sets the text of the label
     */
    public void setLabelText(String labelText) {
        this.labelText = labelText;
        text.setText(toRichText(labelText));
        text.setUserData(labelText);
    }

    /**
     * prepares plain text for a rich text label, which takes an apostrophe to be a quotation mark: r'1 would be shown
     * as r"1. Text that contains markup is left as it is
     */
    public static String toRichText(String plainText) {
        return plainText.contains("<") ? plainText : plainText.replace("'", "&#39;");
    }

    public Node getV() {
        return v;
    }

    public Shape getShape() {
        return shape;
    }

    public RichTextLabel getLabel() {
        return this.text;
    }

    public void translate(double dx, double dy) {
        shape.setTranslateX(shape.getTranslateX() + dx);
        shape.setTranslateY(shape.getTranslateY() + dy);
    }

    private Shape createShape(NodeStyle nodeStyle, int size, Color fillColor) {
        final Shape shape;
        int strokeWidth = 2;
        switch (nodeStyle) {
            case BoldSquare:
                strokeWidth = 4;
            case Square:
                shape = new SquareShape(size);
                break;
            default:
            case BoldCircle:
                strokeWidth = 4;
            case Circle:
                shape = new CircleShape(size);
        }
        if (!fillColor.equals(Color.WHITE))
            shape.getStyleClass().add("graph-node-hollow");

        shape.setStroke(Color.BLACK);
        shape.setFill(fillColor);
        shape.setStrokeWidth(strokeWidth);
        shape.setUserData(nodeStyle);
        return shape;
    }

    public NodeStyle getReactionNodeShape() {
        return reactionNodeStyle;
    }

    public NodeStyle getFoodNodeShape() {
        return foodNodeStyle;
    }

    public NodeStyle getAndNodeShape() {
        return andNodeStyle;
    }

    public int getReactionNodeSize() {
        return reactionNodeSize;
    }

    public int getFoodNodeSize() {
        return foodNodeSize;
    }

    public int getAndNodeSize() {
        return andNodeSize;
    }

    public NodeStyle getMoleculeNodeShape() {
        return moleculeNodeStyle;
    }

    public int getMoleculeNodeSize() {
        return moleculeNodeSize;
    }

    public Color getReactionNodeFillColor() {
        return reactionNodeFillColor;
    }

    public Color getMoleculeNodeFillColor() {
        return moleculeNodeFillColor;
    }

    public Color getFoodNodeFillColor() {
        return foodNodeFillColor;
    }

    public Color getAndNodeFillColor() {
        return andNodeFillColor;
    }

    public static NodeView createNullNodeView() {
        return new NodeView();
    }
}
