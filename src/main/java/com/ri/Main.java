package com.ri;


import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;

import javax.swing.*;
import javax.swing.border.BevelBorder;
import javax.swing.border.Border;

import ws.schild.jave.EncoderException;

public class Main extends JFrame {
    private static final Border errorBorder = BorderFactory.createBevelBorder(
            BevelBorder.RAISED,
            new Color(0.9f, 0.1f, 0.0f, 1.0f), new Color(0.9f, 0.0f, 0.5f, 1.0f)
    );
    private static final Border warnBorder  = BorderFactory.createBevelBorder(
            BevelBorder.RAISED,
            new Color(0.9f, 0.6f, 0.0f, 1.0f), new Color(0.9f, 0.6f, 0.5f, 1.0f)
    );

    private static final Border fieldFocusBorder   = BorderFactory.createLoweredBevelBorder();
    private static final Border fieldUnfocusBorder = BorderFactory.createRaisedBevelBorder();

    private final GridBagConstraints gbc = new GridBagConstraints();

    private boolean workingOn = false;

    public Main() {
        super("<STS>");
        setLayout(new GridBagLayout());

        Thread.UncaughtExceptionHandler defaultHandler = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            JOptionPane.showMessageDialog(Main.this, e.getMessage(), "UNEXPECTED ERROR", JOptionPane.ERROR_MESSAGE);
            defaultHandler.uncaughtException(t, e);
        });

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                if (!workingOn) {
                    dispose();
                    System.exit(0);
                    return;
                }

                int conf = JOptionPane.showConfirmDialog(
                        Main.this,
                        "Still working on audio transcription? Are you sure you want to exit?",
                        "Confirm Exit",
                        JOptionPane.YES_NO_OPTION,
                        JOptionPane.WARNING_MESSAGE
                );

                if (conf == JOptionPane.YES_OPTION) {
                    dispose();
                    System.exit(0);
                }
            }
        });

        BufferedImage iconImage = getIcon();
        setIconImage(iconImage);

        int width  = 1080;
        int height = 240;

        gbc.fill = GridBagConstraints.BOTH;

        JLabel labelIn  = new JLabel("Input Audio File");
        JLabel labelOut = new JLabel("Output SRT File");

        JTextField textFieldIn  = getFileField(true);
        JTextField textFieldOut = getFileField(false);

        JButton chooserIn  = getFileChooserButton(textFieldIn, true);
        JButton chooserOut = getFileChooserButton(textFieldOut, false);

        JButton run = getRunButton(iconImage, textFieldIn, textFieldOut);

        textFieldIn.addActionListener(_ -> textFieldOut.grabFocus());
        textFieldOut.addActionListener(_ -> {
            if (!workingOn) {
                submit(textFieldIn, textFieldOut, run);
            }
        });

        add(labelIn, 0, 0, 1, 1, 0.01, 0);
        add(textFieldIn, 1, 0, 1, 1, 1, 0);
        add(chooserIn, 2, 0, 1, 1, 0.01, 0);

        add(labelOut, 0, 2, 1, 1, 0.01, 0);
        add(textFieldOut, 1, 2, 1, 1, 1, 0);
        add(chooserOut, 2, 2, 1, 1, 0.01, 0);

        add(run, 1, 3, 1, 1, 0, 0);

        setSize(new Dimension(width, height));
        setLocationRelativeTo(null);
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setVisible(true);
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(Main::new);
    }

    private JButton getRunButton(final BufferedImage iconImage, final JTextField textFieldIn, final JTextField textFieldOut) {
        JButton run = new JButton("Run", new ImageIcon(iconImage.getScaledInstance(16, 16, Image.SCALE_SMOOTH)));
        run.addActionListener(_ -> submit(textFieldIn, textFieldOut, run));
        return run;
    }

    @SuppressWarnings("D")
    private void submit(final JTextField textFieldIn, final JTextField textFieldOut, final JButton run) {
        if (workingOn) {
            JOptionPane.showMessageDialog(this, "Already Working on", null, JOptionPane.ERROR_MESSAGE);
            return;
        }

        String in  = textFieldIn.getText();
        String out = textFieldOut.getText();

        if (in.isEmpty() || out.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Please enter file name", null, JOptionPane.ERROR_MESSAGE);
            return;
        }

        File inFile  = new File(in);
        File outFile = new File(out);

        if (!inFile.isAbsolute()) {
            JOptionPane.showMessageDialog(
                    this, "Please provide absolute file path for input audio file",
                    null, JOptionPane.ERROR_MESSAGE
            );
            return;
        }

        if (!outFile.isAbsolute()) {
            JOptionPane.showMessageDialog(
                    this, "Please provide absolute file path for output SRT file",
                    null, JOptionPane.ERROR_MESSAGE
            );
            return;
        }

        if (!inFile.exists() || !inFile.isFile()) {
            JOptionPane.showMessageDialog(this, "Input audio file does not exist", null, JOptionPane.ERROR_MESSAGE);
            return;
        }

        boolean createdNewFile = false;
        if (outFile.exists()) {
            if (outFile.isFile()) {
                int conf = JOptionPane.showConfirmDialog(
                        this, "Output SRT file already exists. Do You wish to overwrite it?",
                        null, JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE
                );

                if (conf != JOptionPane.YES_OPTION) {
                    return;
                }
            } else {
                JOptionPane.showMessageDialog(this, "Output SRT file is invalid", null, JOptionPane.ERROR_MESSAGE);
                return;
            }
        } else {
            try {
                createdNewFile = outFile.createNewFile();
            } catch (IOException e) {
                JOptionPane.showMessageDialog(
                        this, "Output SRT file: Create Permission Denied",
                        null, JOptionPane.ERROR_MESSAGE
                );
                return;
            }
        }

        if (!outFile.canWrite()) {
            JOptionPane.showMessageDialog(
                    this, "Output SRT file: Write Permission Denied",
                    null, JOptionPane.ERROR_MESSAGE
            );
            return;
        }

        if (createdNewFile) outFile.delete();

        run.setEnabled(false);
        run.setText("Working On It...");
        workingOn = true;

        Thread t = new Thread(() -> {
            try {
                Utils.convertSpeechToSubtitle(inFile, outFile);
                JOptionPane.showMessageDialog(
                        this, "Finished, SRT file: '" + outFile + "' Successfully Generated",
                        null, JOptionPane.INFORMATION_MESSAGE
                );
            } catch (IOException ex) {
                JOptionPane.showMessageDialog(this, ex.getMessage(), "Something went wrong with IO", JOptionPane.ERROR_MESSAGE);
            } catch (EncoderException ex) {
                JOptionPane.showMessageDialog(this, "Invalid Audio File", ex.getMessage(), JOptionPane.ERROR_MESSAGE);
            } catch (Throwable ex) {
                JOptionPane.showMessageDialog(
                        this, ex.getClass().getName() + ": " + ex.getMessage(),
                        "ERROR", JOptionPane.ERROR_MESSAGE
                );
            }

            workingOn = false;
            run.setEnabled(true);
            run.setText("Run");
        });
        t.start();
    }

    private void validateFileField(JTextField fileField, boolean exist) {
        String text = fileField.getText().trim();

        if (text.startsWith("\"") && text.endsWith("\"")) {
            text = text.substring(1, text.length() - 1);
        }

        File file = new File(text);
        if ((exist && (!file.exists() || !file.isFile())) || (!exist && (file.exists() && !file.isFile())) || !file.isAbsolute()) {
            fileField.setBorder(errorBorder);
            fileField.setToolTipText("File Does Not Exist or is a directory");
        } else {
            if (!exist && file.exists()) {
                fileField.setToolTipText("Output file already exist, may need to overwrite it");
                fileField.setBorder(warnBorder);
            } else {
                fileField.setToolTipText(null);
                fileField.setBorder(fieldUnfocusBorder);
            }
            fileField.setText(file.getAbsolutePath());
        }
    }

    private JTextField getFileField(boolean exist) {
        JTextField fileField = new JTextField();
        fileField.setBorder(fieldUnfocusBorder);
        fileField.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                super.focusGained(e);
                fileField.setBorder(fieldFocusBorder);
            }

            @Override
            public void focusLost(FocusEvent e) {
                super.focusLost(e);
                validateFileField(fileField, exist);
            }
        });
        return fileField;
    }

    private JButton getFileChooserButton(JTextField fileField, boolean exist) {
        JFileChooser fileChooser = new JFileChooser();
        fileChooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        fileChooser.addActionListener(e -> {
            if (e.getActionCommand().equals(JFileChooser.APPROVE_SELECTION)) {
                fileField.setText(fileChooser.getSelectedFile().getAbsolutePath());
                validateFileField(fileField, exist);
            }
        });

        JButton fileButton = new JButton("Select File", UIManager.getIcon("FileView.directoryIcon"));
        fileButton.addActionListener(_ -> fileChooser.showOpenDialog(this));
        return fileButton;
    }

    private BufferedImage getIcon() {
        BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Graphics2D    g     = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(1, 1, 1, 1f));
        g.setStroke(new BasicStroke(5.5f));

        g.fillOval(0, 0, 64, 64);

        g.setXORMode(Color.BLACK);

        g.setColor(Color.RED);
        g.fillOval(0, 0, 60, 60);
        g.setColor(Color.GREEN);
        g.fillOval(0, 0, 50, 50);
        g.setColor(Color.BLUE);
        g.fillOval(0, 0, 40, 40);

        g.setColor(Color.ORANGE);
        g.fillOval(35, 25, 60, 60);
        g.setColor(Color.PINK);
        g.fillOval(50, 40, 40, 40);
        g.setColor(Color.WHITE);
        g.fillOval(60, 60, 30, 30);

        g.setPaintMode();

        g.setColor(Color.PINK);
        g.setFont(new Font("Arial", Font.BOLD, 68));
        g.drawString("S", 8, 56);

        g.setColor(Color.WHITE);
        g.setFont(new Font("Arial", Font.BOLD, 62));
        g.drawString("S", 11, 53);

        g.dispose();
        return image;
    }


    private void add(JComponent c, int x, int y, int width, int height, double weightx, double weighty) {
        gbc.gridx      = x;
        gbc.gridy      = y;
        gbc.gridwidth  = width;
        gbc.gridheight = height;
        gbc.weightx    = weightx;
        gbc.weighty    = weighty;

        gbc.insets = new Insets(2, 2, 8, 2);
        this.add(c, gbc);
    }
}
